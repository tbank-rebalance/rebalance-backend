package com.rebalance.integration.pseudobank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Проверяет HTTP-интеграцию с банком, сохранение и ошибки импорта. */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
@Sql(statements = """
		INSERT INTO "user" (user_id, email, password_hash) VALUES (201, 'bank-owner@example.com', 'unused');
		INSERT INTO pseudobank_owner_link (user_id, owner_id) VALUES (201, 'owner-001');
		""")
class PseudobankImportTests {

	private static final List<String> REQUESTS = Collections.synchronizedList(new ArrayList<>());
	private static final HttpServer SERVER = startServer();
	private static volatile Map<String, Reply> replies = Map.of();
	private static final String ACCOUNTS = """
			[
			{"id":"acc-001","ownerId":"owner-001","currency":"RUB"},
			{"id":"acc-002","ownerId":"owner-001","currency":"RUB"},
			{"id":"acc-003","ownerId":"owner-002","currency":"RUB"}
			]
			""";
	private static final String TRANSFER = """
			{"id":"tx-transfer","accountId":"%s","amount":"500.00","currency":"RUB","occurredAt":"2026-11-01T00:00:00+04:00",
			"type":"TRANSFER","sourceAccountId":"acc-001","destinationAccountId":"acc-002"}
			""";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcClient jdbcClient;

	/** Направляет HTTP-клиент приложения на локальный сервер тестовых ответов. */
	@DynamicPropertySource
	static void bankUrl(DynamicPropertyRegistry registry) {
		registry.add(
				"pseudobank.base-url",
				() -> "http://127.0.0.1:" + SERVER.getAddress().getPort());
	}

	/** Останавливает сервер после проверки. */
	@AfterAll
	static void stopServer() {
		SERVER.stop(0);
	}

	/** Сбрасывает список запросов между сценариями. */
	@BeforeEach
	void resetRequests() {
		REQUESTS.clear();
		replies = Map.of();
	}

	/** Сохраняет перевод один раз, даже если банк вернул его на обеих сторонах. */
	@Test
	void importsOnlyOwnedAccountsAndDeduplicatesTransfer() throws Exception {
		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11", Reply.ok("[" + TRANSFER.formatted("acc-001") + "]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("[" + TRANSFER.formatted("acc-002") + "]"));

		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(1))
				.andExpect(jsonPath("$.skippedCount").value(1))
				.andExpect(jsonPath("$.rejectedCount").value(0));
		assertThat(REQUESTS)
				.containsExactly(
						"/accounts",
						"/accounts/acc-001/transactions?month=2026-11",
						"/accounts/acc-002/transactions?month=2026-11");

		var transfer = jdbcClient.sql("""
				SELECT source.external_account_id AS debit, destination.external_account_id AS credit, t.transaction_date
				FROM transaction t
				JOIN bank_account source ON source.account_id = t.source_account_id
				JOIN bank_account destination ON destination.account_id = t.destination_account_id
				WHERE t.user_id = 201
				""").query().singleRow();
		assertThat(transfer).containsEntry("debit", "acc-001").containsEntry("credit", "acc-002");
		assertThat(transfer.get("transaction_date").toString()).startsWith("2026-10-31 20:00:00");

		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(0))
				.andExpect(jsonPath("$.skippedCount").value(2));
	}

	/** Пропускает невалидную запись в смешанной выписке. */
	@Test
	void importsValidOperationsFromMixedStatement(CapturedOutput output) throws Exception {
		String invalid = """
				{"id":"tx-invalid","accountId":"acc-001","amount":42,"currency":"RUB","occurredAt":"2026-11-01T10:00:00+04:00","type":"PURCHASE","description":"secret-personal-data"}
				""";
		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11",
						Reply.ok("[" + invalid + "," + TRANSFER.formatted("acc-001") + "]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("[]"));
		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(1))
				.andExpect(jsonPath("$.rejectedCount").value(1));
		assertThat(output.getOut()).contains("неверные поля=1").doesNotContain("secret-personal-data", "tx-invalid");
	}

	/** Некорректное текстовое поле отклоняется отдельно от валидной строки. */
	@Test
	void rejectsNullCharactersWithoutDiscardingValidOperations() throws Exception {
		String valid = """
				{"id":"valid","accountId":"acc-001","amount":"1.00","currency":"RUB","occurredAt":"2026-11-10T10:00:00+04:00","type":"PURCHASE"}
				""";
		String invalid = """
				{"id":"invalid","accountId":"acc-001","amount":"1.00","currency":"RUB","occurredAt":"2026-11-10T10:00:00+04:00","type":"PURCHASE","description":"bad\\u0000value"}
				""";
		replies = Map.of(
				"/accounts",
				Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11",
				Reply.ok("[" + valid + "," + invalid + "]"),
				"/accounts/acc-002/transactions?month=2026-11",
				Reply.ok("[]"));
		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(1))
				.andExpect(jsonPath("$.rejectedCount").value(1));
		assertThat(jdbcClient
						.sql("SELECT external_transaction_id FROM transaction WHERE user_id = 201")
						.query(String.class)
						.list())
				.containsExactly("valid");
	}

	/** Полностью некорректная выписка не создаёт счета или операции. */
	@Test
	void rejectsStatementWithoutAnyValidOperation() throws Exception {
		String invalid = """
				[{"id":"bad","accountId":"acc-001","currency":"RUB","occurredAt":"2026-11-10T10:00:00+04:00","type":"PURCHASE"}]
				""";
		replies = Map.of(
				"/accounts",
				Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11",
				Reply.ok(invalid),
				"/accounts/acc-002/transactions?month=2026-11",
				Reply.ok("[]"));
		mvc.perform(importRequest()).andExpect(status().isInternalServerError());
		assertThat(jdbcClient
						.sql("SELECT count(*) FROM transaction WHERE user_id = 201")
						.query(Integer.class)
						.single())
				.isZero();
		assertThat(jdbcClient
						.sql("SELECT count(*) FROM bank_account WHERE user_id = 201")
						.query(Integer.class)
						.single())
				.isZero();
	}

	/** Возврат и пополнение сохраняются со счётом зачисления. */
	@Test
	void importsRefundAndTopUpWithDestinationAccount() throws Exception {
		String template = """
				{"id":"%s","accountId":"acc-001","amount":"10.00","currency":"RUB","occurredAt":"2026-11-10T10:00:00+04:00","type":"%s"}
				""";
		replies = Map.of(
				"/accounts",
				Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11",
				Reply.ok("[" + template.formatted("refund", "REFUND") + "," + template.formatted("topup", "TOP_UP")
						+ "]"),
				"/accounts/acc-002/transactions?month=2026-11",
				Reply.ok("[]"));
		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(2));
		var rows = jdbcClient.sql("""
				SELECT tt.name AS type, a.external_account_id AS account, t.source_account_id
				FROM transaction t JOIN transaction_type tt ON tt.id = t.transaction_type_id
				JOIN bank_account a ON a.account_id = t.destination_account_id
				WHERE t.user_id = 201 ORDER BY tt.name
				""").query().listOfRows();
		assertThat(rows).hasSize(2);
		assertThat(rows).extracting(row -> row.get("type")).containsExactly("REFUND", "TOP_UP");
		assertThat(rows)
				.allSatisfy(row ->
						assertThat(row).containsEntry("account", "acc-001").containsEntry("source_account_id", null));
	}

	/** Разные ID с одинаковыми датой и суммой обозначают разные операции. */
	@Test
	void keepsDistinctIdsWithIdenticalDetails() throws Exception {
		String template = """
				{"id":"%s","accountId":"acc-001","amount":"1.00","currency":"RUB","occurredAt":"2026-11-10T10:00:00+04:00","type":"PURCHASE"}
				""";
		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11",
						Reply.ok("[" + template.formatted("one") + "," + template.formatted("two") + "]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("[]"));
		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(2));
		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.skippedCount").value(2));
	}

	/** Проверяет границы месяца в зоне псевдобанка, включая начало месяца в предыдущий день UTC. */
	@Test
	void rejectsRowsOutsideBankMonth() throws Exception {
		String template = """
				{"id":"%s","accountId":"acc-001","amount":"1.00","currency":"RUB","occurredAt":"%s","type":"PURCHASE"}
				""";
		String rows = String.join(
				",",
				template.formatted("before", "2026-10-31T23:59:59+04:00"),
				template.formatted("start", "2026-10-31T20:00:00Z"),
				template.formatted("end", "2026-11-30T23:59:59+04:00"),
				template.formatted("after", "2026-12-01T00:00:00+04:00"));
		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11", Reply.ok("[" + rows + "]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("[]"));
		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(2))
				.andExpect(jsonPath("$.rejectedCount").value(2));
		assertThat(jdbcClient
						.sql("SELECT external_transaction_id FROM transaction WHERE user_id = 201")
						.query(String.class)
						.list())
				.containsExactlyInAnyOrder("start", "end");
	}

	/** Выписка за месяц доступна фильтру в той же календарной зоне. */
	@Test
	void listsImportedBoundaryOperationsInBankMonth() throws Exception {
		String template = """
				{"id":"%s","accountId":"acc-001","amount":"1.00","currency":"RUB","occurredAt":"%s","type":"PURCHASE"}
				""";
		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11",
						Reply.ok("[" + template.formatted("start", "2026-10-31T20:00:00Z")
								+ "," + template.formatted("end", "2026-11-30T19:59:59Z")
								+ "]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("[]"));
		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(2));
		mvc.perform(get("/transactions")
						.principal(() -> "201")
						.param("from", "2026-11-01")
						.param("to", "2026-11-30"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(2));
		mvc.perform(get("/transactions")
						.principal(() -> "201")
						.param("from", "2026-11-01")
						.param("to", "2026-11-01"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1));
		mvc.perform(get("/transactions")
						.principal(() -> "201")
						.param("from", "2026-10-31")
						.param("to", "2026-10-31"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items").isEmpty());
	}

	/** Привязывает операции к бюджету выписки и позволяет назначить категорию владельца. */
	@Test
	void assignsCategoryToImportedOperationWithOwnedMonthlyBudget() throws Exception {
		jdbcClient
				.sql(
						"INSERT INTO budget (budget_id, user_id, month, total_amount) VALUES (301, 201, '2026-11-01', 10000)")
				.update();
		jdbcClient
				.sql(
						"INSERT INTO category (category_id, budget_id, name, limit_type_id, limit_value) VALUES (301, 301, 'Food', 2, 1000)")
				.update();
		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11", Reply.ok("[" + TRANSFER.formatted("acc-001") + "]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("[]"));
		mvc.perform(importRequest()).andExpect(status().isOk());
		int transactionId = jdbcClient
				.sql("SELECT transaction_id FROM transaction WHERE user_id = 201 AND budget_id = 301")
				.query(Integer.class)
				.single();
		mvc.perform(put("/transactions/{id}/category", transactionId)
						.principal(() -> "201")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":301}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.categoryId").value(301));
	}

	/** Без бюджета операция сохраняется и получает категорию после его создания. */
	@Test
	void assignsCategoryWhenBudgetIsCreatedAfterImport() throws Exception {
		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11", Reply.ok("[" + TRANSFER.formatted("acc-001") + "]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("[]"));
		mvc.perform(importRequest()).andExpect(status().isOk());
		int transactionId = jdbcClient
				.sql("SELECT transaction_id FROM transaction WHERE user_id = 201 AND budget_id IS NULL")
				.query(Integer.class)
				.single();
		jdbcClient
				.sql(
						"INSERT INTO budget (budget_id, user_id, month, total_amount) VALUES (302, 201, '2026-11-01', 10000), (303, 201, '2026-10-01', 10000)")
				.update();
		jdbcClient
				.sql(
						"INSERT INTO category (category_id, budget_id, name, limit_type_id, limit_value) VALUES (302, 302, 'Food', 2, 1000), (303, 303, 'Wrong month', 2, 1000)")
				.update();
		mvc.perform(put("/transactions/{id}/category", transactionId)
						.principal(() -> "201")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":303}"))
				.andExpect(status().isNotFound());
		mvc.perform(put("/transactions/{id}/category", transactionId)
						.principal(() -> "201")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":302}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.categoryId").value(302));
		assertThat(jdbcClient
						.sql("SELECT budget_id FROM transaction WHERE transaction_id = :id")
						.param("id", transactionId)
						.query(Integer.class)
						.single())
				.isEqualTo(302);
	}

	/** Пустая выписка считается успешным импортом с нулём новых операций. */
	@Test
	void importsEmptyStatements() throws Exception {
		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11", Reply.ok("[]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("[]"));
		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(0));
	}

	/** Ошибка формы второй выписки не оставляет частично записанный импорт. */
	@Test
	void returns500WithoutWritingOnUnreadableStatement() throws Exception {
		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11", Reply.ok("[" + TRANSFER.formatted("acc-001") + "]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("{\"unexpected\":[]}"));
		mvc.perform(importRequest()).andExpect(status().isInternalServerError());
		assertThat(jdbcClient
						.sql("SELECT count(*) FROM bank_account WHERE user_id = 201")
						.query(Integer.class)
						.single())
				.isZero();
	}

	/** Передаёт задержку банка и использует 60 секунд при отсутствии заголовка. */
	@Test
	void returns503WithBankOrDefaultRetryAfter() throws Exception {
		replies = Map.of("/accounts", new Reply(503, "17", "{}"));
		mvc.perform(importRequest())
				.andExpect(status().isServiceUnavailable())
				.andExpect(header().string("Retry-After", "17"));
		replies = Map.of("/accounts", new Reply(503, null, "{}"));
		mvc.perform(importRequest())
				.andExpect(status().isServiceUnavailable())
				.andExpect(header().string("Retry-After", "60"));
	}

	/** Готовит запрос импорта за ноябрь от привязанного пользователя. */
	private static MockHttpServletRequestBuilder importRequest() {
		return post("/transactions/import").principal(() -> "201").param("month", "2026-11");
	}

	/** Запускает локальный HTTP-сервер с управляемыми выписками. */
	private static HttpServer startServer() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", PseudobankImportTests::respond);
			server.start();
			return server;
		} catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	/** Возвращает подготовленный ответ и записывает фактический URL. */
	private static void respond(HttpExchange exchange) throws IOException {
		try (exchange) {
			String uri = exchange.getRequestURI().toString();
			REQUESTS.add(uri);
			Reply reply = replies.getOrDefault(uri, new Reply(404, null, "{}"));
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			if (reply.retryAfter() != null) {
				exchange.getResponseHeaders().set("Retry-After", reply.retryAfter());
			}
			byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(reply.status(), body.length);
			exchange.getResponseBody().write(body);
		}
	}

	/** Тестовый HTTP-ответ псевдобанка. */
	private record Reply(int status, String retryAfter, String body) {

		/** Создаёт ответ с успешным статусом. */
		static Reply ok(String body) {
			return new Reply(200, null, body);
		}
	}

	/** Проверяет применение созданного через API правила при импорте. */
	@Test
	void automaticallyClassifiesImportedOperation() throws Exception {
		jdbcClient.sql("""
				INSERT INTO budget (
					budget_id, user_id, month, total_amount
				)
				VALUES (301, 201, '2026-11-01', 10000)
				""").update();

		jdbcClient.sql("""
				INSERT INTO category (
					category_id, budget_id, name, limit_type_id, limit_value
				)
				VALUES (301, 301, 'Продукты', 2, 1000)
				""").update();

		// Создаём правило классификации через новый HTTP API
		mvc.perform(post("/api/budgets/301/classification-rules")
						.principal(() -> "201")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
									"categoryId": 301,
									"mcc": "5411",
									"priority": 10,
									"active": true
								}
								"""))
				.andExpect(status().isCreated());

		// Псевдобанк возвращает банковскую операцию
		String purchase = """
				{
					"id": "tx-food",
					"accountId": "acc-001",
					"amount": "500.00",
					"currency": "RUB",
					"occurredAt": "2026-11-15T12:00:00+04:00",
					"type": "PURCHASE",
					"merchant": "Магнит",
					"mcc": "5411",
					"description": "Покупка продуктов"
				}
				""";

		replies = Map.of(
				"/accounts", Reply.ok(ACCOUNTS),
				"/accounts/acc-001/transactions?month=2026-11", Reply.ok("[" + purchase + "]"),
				"/accounts/acc-002/transactions?month=2026-11", Reply.ok("[]"));

		// Выполняем импорт
		mvc.perform(importRequest())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(1))
				.andExpect(jsonPath("$.rejectedCount").value(0));

		// Проверяем результат классификации в базе данных
		var transaction = jdbcClient.sql("""
				SELECT t.budget_id,
					t.category_id,
					cm.name AS method
				FROM transaction t
				JOIN classification_method cm
					ON cm.id = t.classification_method_id
				WHERE t.user_id = 201
				AND t.external_transaction_id = 'tx-food'
				""").query().singleRow();

		assertThat(transaction)
				.containsEntry("budget_id", 301)
				.containsEntry("category_id", 301)
				.containsEntry("method", "AUTO");
	}
}
