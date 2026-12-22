package com.rebalance.controller.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.CreateCategoryRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateCategoryLimitsRequest;
import com.rebalance.entity.user.User;
import com.rebalance.integration.pseudobank.PseudobankClient;
import com.rebalance.repository.user.UserRepository;
import com.rebalance.service.auth.JwtTokenService;
import com.rebalance.service.budget.BudgetService;
import com.rebalance.service.budget.CategoryService;
import com.rebalance.service.transaction.BankImportService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Проверяет актуальность аналитики на PostgreSQL с реальной JWT-аутентификацией. */
@SpringBootTest(properties = {"transactions.time-zone=+04:00", "pseudobank.time-zone=UTC"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class BudgetAnalyticsControllerTest {
	private static final YearMonth MONTH = YearMonth.of(2026, 12);
	private static final String URL = "/api/budgets/{id}/analytics";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtTokenService tokens;

	@Autowired
	private UserRepository users;

	@Autowired
	private BudgetService budgets;

	@Autowired
	private CategoryService categories;

	@Autowired
	private BankImportService bank;

	@Autowired
	private JdbcTemplate jdbc;

	@MockitoBean
	private PseudobankClient pseudobank;

	@Autowired
	private ObjectMapper json;

	private User owner;
	private User other;
	private String token;
	private int account;
	private int secondAccount;

	@BeforeEach
	void setUp() {
		owner = newUser();
		other = newUser();
		token = "Bearer " + tokens.issue(owner);
		account = createAccount(owner.getId());
		secondAccount = createAccount(owner.getId());
	}

	@AfterEach
	void cleanUp() {
		users.deleteById(owner.getId());
		users.deleteById(other.getId());
	}

	@Test
	void protectsAnalyticsAndDocumentsContract() throws Exception {
		int id = createBudget(1000);
		mvc.perform(get(URL, id)).andExpect(status().isUnauthorized());
		mvc.perform(get(URL, id).header(AUTHORIZATION, "Bearer invalid")).andExpect(status().isUnauthorized());
		mvc.perform(get(URL, id)
						.header(AUTHORIZATION, "Bearer " + tokens.issue(other))
						.param("userId", owner.getId().toString()))
				.andExpect(status().isNotFound());
		mvc.perform(get(URL, Integer.MAX_VALUE).header(AUTHORIZATION, token)).andExpect(status().isNotFound());
		mvc.perform(get(URL, 0).header(AUTHORIZATION, token)).andExpect(status().isBadRequest());
		analytics(id)
				.andExpect(jsonPath("$.budgetId").value(id))
				.andExpect(jsonPath("$.month").value("2026-12"))
				.andExpect(jsonPath("$.usagePercent").value(0))
				.andExpect(jsonPath("$.categories").isEmpty())
				.andExpect(jsonPath("$.topCategories").isEmpty());
		mvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.paths['/api/budgets/{budgetId}/analytics'].get.responses['404']")
						.exists())
				.andExpect(jsonPath("$.paths['/api/budgets/{budgetId}/analytics'].get.security[0].bearerAuth")
						.exists());
	}

	@Test
	void reflectsImportReassignmentAndChangesOfLimitsAndBudget() throws Exception {
		// 20:00 UTC соответствует началу декабря в Саратове.
		var early = operation("early", 40, BankOperation.Type.PURCHASE, "2026-11-30T20:00:00", account, null);
		var outside = operation("outside", 90, BankOperation.Type.PURCHASE, "2026-11-30T19:59:59", account, null);
		var next = operation("next", 80, BankOperation.Type.PURCHASE, "2026-12-31T20:00:00", account, null);
		bank.importOperations(owner.getId(), List.of(early));
		bank.importOperations(owner.getId(), List.of(outside, next));
		int id = createBudget(1000);
		int food = createCategory(id, "Продукты", 2, 500);
		int transport = createCategory(id, "Транспорт", 2, 0);
		analytics(id)
				.andExpect(jsonPath("$.spentAmount").value(40))
				.andExpect(jsonPath("$.uncategorizedSpentAmount").value(40));

		var purchase = operation("purchase", 600, BankOperation.Type.PURCHASE, "2026-12-15T12:00:00", account, null);
		var refund = operation("refund", 50, BankOperation.Type.REFUND, "2026-12-16T12:00:00", null, account);
		var transfer =
				operation("transfer", 1000, BankOperation.Type.TRANSFER, "2026-12-15T12:00:00", account, secondAccount);
		var topUp = operation("topup", 1000, BankOperation.Type.TOP_UP, "2026-12-15T12:00:00", null, account);
		var batch = List.of(purchase, refund, transfer, topUp);
		assertThat(bank.importOperations(owner.getId(), batch).importedCount()).isEqualTo(4);
		analytics(id)
				.andExpect(jsonPath("$.spentAmount").value(590))
				.andExpect(jsonPath("$.remainingAmount").value(410))
				.andExpect(jsonPath("$.usagePercent").value(59))
				.andExpect(jsonPath("$.topCategories").isEmpty());

		assign("purchase", food);
		assign("refund", food);
		assign("early", transport);
		assign("transfer", food);
		assign("topup", food);
		analytics(id)
				.andExpect(jsonPath("$.spentAmount").value(590))
				.andExpect(jsonPath("$.uncategorizedSpentAmount").value(0))
				.andExpect(jsonPath("$.categories[0].spentAmount").value(550))
				.andExpect(jsonPath("$.categories[0].remainingAmount").value(-50))
				.andExpect(jsonPath("$.categories[0].usagePercent").value(110))
				.andExpect(jsonPath("$.categories[1].spentAmount").value(40))
				.andExpect(jsonPath("$.categories[1].usagePercent").isEmpty())
				.andExpect(jsonPath("$.topCategories[0].categoryId").value(food));

		assign("purchase", transport);
		assertThat(bank.importOperations(owner.getId(), batch).skippedCount()).isEqualTo(4);
		analytics(id)
				.andExpect(jsonPath("$.categories[0].spentAmount").value(-50))
				.andExpect(jsonPath("$.categories[0].usagePercent").value(-10))
				.andExpect(jsonPath("$.categories[1].spentAmount").value(640))
				.andExpect(jsonPath("$.topCategories.length()").value(1))
				.andExpect(jsonPath("$.topCategories[0].categoryId").value(transport));

		categories.updateLimits(
				owner.getId(),
				id,
				new UpdateCategoryLimitsRequest(
						1, Map.of(food, BigDecimal.valueOf(40), transport, BigDecimal.valueOf(60))));
		analytics(id)
				.andExpect(jsonPath("$.allocatedAmount").value(1000))
				.andExpect(jsonPath("$.categories[1].limitAmount").value(600))
				.andExpect(jsonPath("$.categories[1].usagePercent").value(106.67));
		budgets.updateBudget(owner.getId(), id, new UpdateBudgetRequest(BigDecimal.valueOf(2000), 0L));
		analytics(id)
				.andExpect(jsonPath("$.totalAmount").value(2000))
				.andExpect(jsonPath("$.spentAmount").value(590))
				.andExpect(jsonPath("$.usagePercent").value(29.5))
				.andExpect(jsonPath("$.categories[1].limitAmount").value(1200))
				.andExpect(jsonPath("$.categories[1].remainingAmount").value(560))
				.andExpect(jsonPath("$.categories[1].usagePercent").value(53.33));

		// Обычный ответ бюджета и аналитика используют один расчет.
		mvc.perform(get("/api/budgets/{id}", id).header(AUTHORIZATION, token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.spentAmount").value(590))
				.andExpect(jsonPath("$.remainingAmount").value(1410));
	}

	@Test
	void handlesZeroBudgetAndExcludesOtherUsersAndMonths() throws Exception {
		int id = createBudget(0);
		createCategory(id, "Продукты", 1, 100);
		int otherAccount = createAccount(other.getId());
		bank.importOperations(
				other.getId(),
				List.of(operation(
						"foreign", 100, BankOperation.Type.PURCHASE, "2026-12-15T12:00:00", otherAccount, null)));
		bank.importOperations(
				owner.getId(),
				List.of(operation("own", 10, BankOperation.Type.PURCHASE, "2026-12-15T12:00:00", account, null)));
		analytics(id)
				.andExpect(jsonPath("$.usagePercent").isEmpty())
				.andExpect(jsonPath("$.spentAmount").value(10))
				.andExpect(jsonPath("$.remainingAmount").value(-10))
				.andExpect(jsonPath("$.categories[0].limitAmount").value(0))
				.andExpect(jsonPath("$.categories[0].usagePercent").isEmpty())
				.andExpect(jsonPath("$.uncategorizedSpentAmount").value(10));
	}

	/** Валютные покупки и возвраты сохраняются, но не меняют рублёвый бюджет. */
	@Test
	void excludesForeignCurrencyFromAllExpenseViews() throws Exception {
		int id = createBudget(1000);
		int food = createCategory(id, "Продукты", 2, 500);
		int usd = createAccount(owner.getId(), "USD");
		bank.importOperations(
				owner.getId(),
				List.of(
						operation(
								"rub-purchase", 100, BankOperation.Type.PURCHASE, "2026-12-15T12:00:00", account, null),
						operation("usd-purchase", 100, BankOperation.Type.PURCHASE, "2026-12-15T12:00:00", usd, null),
						operation("rub-refund", 20, BankOperation.Type.REFUND, "2026-12-16T12:00:00", null, account),
						operation("usd-refund", 30, BankOperation.Type.REFUND, "2026-12-16T12:00:00", null, usd)));
		analytics(id)
				.andExpect(jsonPath("$.spentAmount").value(80))
				.andExpect(jsonPath("$.uncategorizedSpentAmount").value(80));
		for (String externalId : List.of("rub-purchase", "usd-purchase", "rub-refund", "usd-refund")) {
			assign(externalId, food);
		}
		analytics(id)
				.andExpect(jsonPath("$.spentAmount").value(80))
				.andExpect(jsonPath("$.uncategorizedSpentAmount").value(0))
				.andExpect(jsonPath("$.categories[0].spentAmount").value(80))
				.andExpect(jsonPath("$.categories[0].remainingAmount").value(420))
				.andExpect(jsonPath("$.categories[0].usagePercent").value(16));
		mvc.perform(get("/api/budgets/{id}", id).header(AUTHORIZATION, token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.spentAmount").value(80));
		mvc.perform(get("/api/budgets/{id}/categories/{categoryId}", id, food).header(AUTHORIZATION, token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.spentAmount").value(80))
				.andExpect(jsonPath("$.remainingAmount").value(420));
		mvc.perform(get("/transactions").header(AUTHORIZATION, token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(4));
	}

	/** Одна выписка UTC пересекает границу месяцев приложения +04:00. */
	@Test
	void usesSameMonthWhetherBudgetExistsBeforeImportOrNot() throws Exception {
		YearMonth november = MONTH.minusMonths(1);
		int ownerNovember = createBudget(owner, november);
		int ownerDecember = createBudget(owner, MONTH);
		int otherNovember = createBudget(other, november);
		int wrongCategory = createCategory(ownerNovember, "Ноябрь", 2, 500);
		int correctCategory = createCategory(ownerDecember, "Декабрь", 2, 500);

		jdbc.update("INSERT INTO pseudobank_owner_link (user_id, owner_id) VALUES (?, ?)", owner.getId(), "owner-44a");
		jdbc.update("INSERT INTO pseudobank_owner_link (user_id, owner_id) VALUES (?, ?)", other.getId(), "owner-44b");
		when(pseudobank.accounts()).thenReturn(List.of(json.readTree("""
						{"id":"acc-44a","ownerId":"owner-44a","currency":"RUB"}
						"""), json.readTree("""
						{"id":"acc-44b","ownerId":"owner-44b","currency":"RUB"}
						""")));
		when(pseudobank.transactions("acc-44a", november)).thenReturn(boundaryRows("acc-44a"));
		when(pseudobank.transactions("acc-44b", november)).thenReturn(boundaryRows("acc-44b"));
		String otherToken = "Bearer " + tokens.issue(other);
		for (String jwt : List.of(token, otherToken)) {
			mvc.perform(post("/transactions/import").header(AUTHORIZATION, jwt).param("month", "2026-11"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.importedCount").value(2));
		}

		assertThat(jdbc.queryForObject(
						"SELECT budget_id FROM transaction WHERE user_id = ? AND external_transaction_id = 'boundary'",
						Integer.class,
						owner.getId()))
				.isEqualTo(ownerDecember);
		assertThat(jdbc.queryForObject(
						"SELECT budget_id FROM transaction WHERE user_id = ? AND external_transaction_id = 'boundary'",
						Integer.class,
						other.getId()))
				.isNull();
		int otherDecember = createBudget(other, MONTH);

		analytics(ownerNovember).andExpect(jsonPath("$.spentAmount").value(10));
		analytics(ownerDecember).andExpect(jsonPath("$.spentAmount").value(20));
		mvc.perform(get(URL, otherNovember).header(AUTHORIZATION, otherToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.spentAmount").value(10));
		mvc.perform(get(URL, otherDecember).header(AUTHORIZATION, otherToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.spentAmount").value(20));

		// В списке транзакций 1 декабря находится ровно та же операция.
		mvc.perform(get("/transactions")
						.header(AUTHORIZATION, token)
						.param("from", "2026-12-01")
						.param("to", "2026-12-01"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].amount").value(20));

		int transactionId = jdbc.queryForObject(
				"SELECT transaction_id FROM transaction WHERE user_id = ? AND external_transaction_id = 'boundary'",
				Integer.class,
				owner.getId());
		// Историческая ошибочная привязка тоже не переносит расход в ноябрь.
		jdbc.update(
				"UPDATE transaction SET budget_id = ?, category_id = ? WHERE transaction_id = ?",
				ownerNovember,
				wrongCategory,
				transactionId);
		analytics(ownerNovember).andExpect(jsonPath("$.spentAmount").value(10));
		analytics(ownerDecember)
				.andExpect(jsonPath("$.uncategorizedSpentAmount").value(20));

		mvc.perform(put("/transactions/{id}/category", transactionId)
						.header(AUTHORIZATION, token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":%d}".formatted(wrongCategory)))
				.andExpect(status().isNotFound());
		assign("boundary", correctCategory);
		analytics(ownerDecember)
				.andExpect(jsonPath("$.uncategorizedSpentAmount").value(0))
				.andExpect(jsonPath("$.categories[0].spentAmount").value(20));

		int otherCategory = categories
				.createCategory(
						other.getId(), otherDecember, new CreateCategoryRequest("Декабрь", 2, BigDecimal.valueOf(500)))
				.categoryId()
				.intValue();
		int otherTransaction = jdbc.queryForObject(
				"SELECT transaction_id FROM transaction WHERE user_id = ? AND external_transaction_id = 'boundary'",
				Integer.class,
				other.getId());
		mvc.perform(put("/transactions/{id}/category", otherTransaction)
						.header(AUTHORIZATION, otherToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":%d}".formatted(otherCategory)))
				.andExpect(status().isOk());
		mvc.perform(get(URL, otherDecember).header(AUTHORIZATION, otherToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.categories[0].spentAmount").value(20));
	}

	private List<JsonNode> boundaryRows(String accountId) {
		return List.of(json.readTree("""
						{"id":"before","accountId":"%s","amount":"10.00","currency":"RUB",
						"occurredAt":"2026-11-30T19:59:59Z","type":"PURCHASE"}
						""".formatted(accountId)), json.readTree("""
						{"id":"boundary","accountId":"%s","amount":"20.00","currency":"RUB",
						"occurredAt":"2026-11-30T20:00:00Z","type":"PURCHASE"}
						""".formatted(accountId)));
	}

	private int createBudget(User user, YearMonth month) {
		return budgets.createBudget(user.getId(), new CreateBudgetRequest(month, BigDecimal.valueOf(1000)))
				.budgetId()
				.intValue();
	}

	private int createBudget(int amount) {
		return budgets.createBudget(owner.getId(), new CreateBudgetRequest(MONTH, BigDecimal.valueOf(amount)))
				.budgetId()
				.intValue();
	}

	private int createCategory(int budgetId, String name, int type, int limit) {
		return categories
				.createCategory(
						owner.getId(), budgetId, new CreateCategoryRequest(name, type, BigDecimal.valueOf(limit)))
				.categoryId()
				.intValue();
	}

	private User newUser() {
		return users.saveAndFlush(new User(UUID.randomUUID() + "@example.com", "test-hash", null, null));
	}

	private int createAccount(int userId) {
		return createAccount(userId, "RUB");
	}

	private int createAccount(int userId, String currency) {
		return jdbc.queryForObject(
				"INSERT INTO bank_account (user_id, currency) VALUES (?, ?) RETURNING account_id",
				Integer.class,
				userId,
				currency);
	}

	private static BankOperation operation(
			String id, int amount, BankOperation.Type type, String date, Integer debit, Integer credit) {
		return new BankOperation(
				id, BigDecimal.valueOf(amount), type, LocalDateTime.parse(date), debit, credit, null, null, null);
	}

	private void assign(String externalId, int categoryId) throws Exception {
		int id = jdbc.queryForObject(
				"SELECT transaction_id FROM transaction WHERE user_id = ? AND external_transaction_id = ?",
				Integer.class,
				owner.getId(),
				externalId);
		mvc.perform(put("/transactions/{id}/category", id)
						.header(AUTHORIZATION, token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":%d}".formatted(categoryId)))
				.andExpect(status().isOk());
	}

	private ResultActions analytics(int id) throws Exception {
		return mvc.perform(get(URL, id).header(AUTHORIZATION, token)).andExpect(status().isOk());
	}
}
