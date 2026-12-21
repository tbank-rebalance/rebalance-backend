package com.rebalance.service.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.domain.transaction.BankOperation.Type;
import com.rebalance.repository.transaction.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Проверяет фактическую уникальность и откат операций на PostgreSQL. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class BankImportServiceTests {

	@Autowired
	private BankImportService importService;

	@Autowired
	private JdbcClient jdbcClient;

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private int userId;
	private int accountId;

	/** Создаёт отдельного пользователя для каждого сценария. */
	@BeforeEach
	void createOwner() {
		userId = createUser();
		accountId = createAccount(userId);
	}

	/** Сохраняет новые операции, пропускает повторы и не перезаписывает исходную операцию. */
	@Test
	void importsFirstMixedAndRepeatedBatches() {
		BankOperation first = operation("first", "10.00");
		BankOperation changed = operation("first", "99.00");
		BankOperation second = operation("second", "10.00");

		assertThat(importService.importOperations(userId, List.of())).isEqualTo(new BankImportService.Result(0, 0));
		assertThat(importService.importOperations(userId, List.of(first)))
				.isEqualTo(new BankImportService.Result(1, 0));
		assertThat(importService.importOperations(userId, List.of(changed, second, second)))
				.isEqualTo(new BankImportService.Result(1, 2));
		assertThat(importService.importOperations(userId, List.of(first, second)))
				.isEqualTo(new BankImportService.Result(0, 2));
		assertThat(countOperations()).isEqualTo(2);

		BigDecimal originalAmount = jdbcClient
				.sql("""
				SELECT amount FROM transaction WHERE user_id = :userId AND external_transaction_id = 'first'
				""")
				.param("userId", userId)
				.query(BigDecimal.class)
				.single();
		assertThat(originalAmount).isEqualByComparingTo("10.00");
	}

	/** Проверяет, что внешний ID сам по себе не мешает другому пользователю импортировать свою операцию. */
	@Test
	void scopesDuplicatesToUser() {
		int otherUserId = createUser();
		BankOperation operation = operation("shared-id", "10.00");
		BankOperation otherOperation = operation("shared-id", "10.00", createAccount(otherUserId));

		assertThat(importService.importOperations(userId, List.of(operation)))
				.isEqualTo(new BankImportService.Result(1, 0));
		assertThat(importService.importOperations(otherUserId, List.of(otherOperation)))
				.isEqualTo(new BankImportService.Result(1, 0));
		assertThat(importService.importOperations(otherUserId, List.of(otherOperation)))
				.isEqualTo(new BankImportService.Result(0, 1));
	}

	/** Проверяет, что два параллельных пакета сохраняют совпавшие операции ровно один раз. */
	@Test
	void importsOverlappingBatchesConcurrently() throws Exception {
		BankOperation first = operation("first", "10.00");
		BankOperation second = operation("second", "20.00");
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var one = executor.submit(() -> importAfterStart(ready, start, List.of(first, second)));
			var two = executor.submit(() -> importAfterStart(ready, start, List.of(second, first)));
			boolean bothReady = ready.await(10, TimeUnit.SECONDS);
			start.countDown();
			assertThat(bothReady).isTrue();

			assertThat(List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(new BankImportService.Result(2, 0), new BankImportService.Result(0, 2));
			assertThat(countOperations()).isEqualTo(2);
		}
	}

	/** Проверяет, что нарушение другого ограничения не считается повтором и откатывает пакет. */
	@Test
	void propagatesOtherConstraintViolationsAndRollsBackBatch() {
		assertThatThrownBy(() -> importService.importOperations(
						userId, List.of(operation("first", "10.00"), operation("invalid", "-1.00"))))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(countOperations()).isZero();

		assertThat(importService.importOperations(userId, List.of(operation("first", "10.00"))))
				.isEqualTo(new BankImportService.Result(1, 0));
	}

	/** Проверяет обязательные счета и направление операций. */
	@Test
	void requiresAccountsMatchingOperationType() {
		for (Type type : Type.values()) {
			assertThatThrownBy(() -> new BankOperation(
							"id",
							BigDecimal.TEN,
							type,
							LocalDateTime.of(2026, 12, 1, 12, 0),
							null,
							null,
							null,
							null,
							null))
					.isInstanceOf(IllegalArgumentException.class);
		}
		assertThatThrownBy(() -> new BankOperation(
						"id",
						BigDecimal.TEN,
						Type.TRANSFER,
						LocalDateTime.of(2026, 12, 1, 12, 0),
						accountId,
						accountId,
						null,
						null,
						null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(new BankOperation(
								"refund",
								BigDecimal.TEN,
								Type.REFUND,
								LocalDateTime.of(2026, 12, 1, 12, 0),
								null,
								accountId,
								null,
								null,
								null)
						.destinationAccountId())
				.isEqualTo(accountId);
	}

	/** Проверяет связь со счётом владельца и запрет записи со счётом другого пользователя. */
	@Test
	void acceptsOnlyOwnedAccounts() {
		int ownAccountId = createAccount(userId);
		int foreignAccountId = createAccount(createUser());
		assertThatThrownBy(
						() -> importService.importOperations(userId, List.of(operationWithAccount(foreignAccountId))))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(countOperations()).isZero();

		assertThat(importService.importOperations(userId, List.of(operationWithAccount(ownAccountId))))
				.isEqualTo(new BankImportService.Result(1, 0));
		Integer savedAccountId = jdbcClient
				.sql("SELECT source_account_id FROM transaction WHERE user_id = :userId")
				.param("userId", userId)
				.query(Integer.class)
				.single();
		assertThat(savedAccountId).isEqualTo(ownAccountId);
	}

	/** Дожидается общего сигнала и запускает независимую транзакцию импорта. */
	private BankImportService.Result importAfterStart(
			CountDownLatch ready, CountDownLatch start, List<BankOperation> operations) throws InterruptedException {
		ready.countDown();
		if (!start.await(10, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Не получен сигнал запуска");
		}
		return importService.importOperations(userId, operations);
	}

	/** Создаёт учётную запись в БД. */
	private int createUser() {
		return jdbcClient
				.sql("""
				INSERT INTO "user" (email, password_hash) VALUES (:email, 'test-hash') RETURNING user_id
				""")
				.param("email", UUID.randomUUID() + "@example.com")
				.query(Integer.class)
				.single();
	}

	/** Создаёт счёт указанного пользователя. */
	private int createAccount(int ownerId) {
		return jdbcClient
				.sql("""
				INSERT INTO bank_account (user_id, currency) VALUES (:ownerId, 'RUB') RETURNING account_id
				""")
				.param("ownerId", ownerId)
				.query(Integer.class)
				.single();
	}

	/** Возвращает число операций текущего пользователя. */
	private long countOperations() {
		return jdbcClient
				.sql("SELECT count(*) FROM transaction WHERE user_id = :userId")
				.param("userId", userId)
				.query(Long.class)
				.single();
	}

	/** Создаёт операцию со счётом текущего пользователя. */
	private BankOperation operation(String externalId, String amount) {
		return operation(externalId, amount, accountId);
	}

	private static BankOperation operation(String externalId, String amount, int accountId) {
		return new BankOperation(
				externalId,
				new BigDecimal(amount),
				Type.PURCHASE,
				LocalDateTime.of(2026, 12, 1, 12, 0),
				accountId,
				null,
				null,
				null,
				null);
	}

	/** Создаёт операцию со счётом списания. */
	private static BankOperation operationWithAccount(int accountId) {
		return new BankOperation(
				"with-account",
				BigDecimal.TEN,
				Type.PURCHASE,
				LocalDateTime.of(2026, 12, 1, 12, 0),
				accountId,
				null,
				"Магазин",
				"5411",
				"Продукты");
	}

	/** Проверяет автоматическую классификацию и сохранение ручной категории. */
	@Test
	void classifiesOperationAndPreservesManualCategory() {
		int budgetId = createBudget(userId);
		int foodCategoryId = createCategory(budgetId, "Продукты");
		int otherCategoryId = createCategory(budgetId, "Другое");

		jdbcClient
				.sql("""
				INSERT INTO classification_rule (
					budget_id, category_id, mcc, priority
				)
				VALUES (:budgetId, :categoryId, '5411', 10)
				""")
				.param("budgetId", budgetId)
				.param("categoryId", foodCategoryId)
				.update();

		BankOperation operation = operationWithAccount(accountId);

		assertThat(importService.importOperations(userId, List.of(operation), YearMonth.of(2026, 12)))
				.isEqualTo(new BankImportService.Result(1, 0));

		var saved = jdbcClient.sql("""
				SELECT t.transaction_id,
					t.budget_id,
					t.category_id,
					cm.name AS method
				FROM transaction t
				JOIN classification_method cm
					ON cm.id = t.classification_method_id
				WHERE t.user_id = :userId
				""").param("userId", userId).query().singleRow();

		assertThat(saved)
				.containsEntry("budget_id", budgetId)
				.containsEntry("category_id", foodCategoryId)
				.containsEntry("method", "AUTO");

		int transactionId = ((Number) saved.get("transaction_id")).intValue();

		assertThat(transactionRepository.updateCategory(userId, transactionId, otherCategoryId))
				.isPresent();

		// Повторно импортируем ту же операцию
		assertThat(importService.importOperations(userId, List.of(operation), YearMonth.of(2026, 12)))
				.isEqualTo(new BankImportService.Result(0, 1));

		var updated = jdbcClient
				.sql("""
				SELECT t.category_id, cm.name AS method
				FROM transaction t
				JOIN classification_method cm
					ON cm.id = t.classification_method_id
				WHERE t.transaction_id = :transactionId
				""")
				.param("transactionId", transactionId)
				.query()
				.singleRow();

		assertThat(updated).containsEntry("category_id", otherCategoryId).containsEntry("method", "MANUAL");

		assertThat(countOperations()).isEqualTo(1);
	}

	/** Проверяет сохранение операции при отсутствии подходящего правила. */
	@Test
	void importsOperationWithoutMatchingCategory() {
		int budgetId = createBudget(userId);
		int categoryId = createCategory(budgetId, "Транспорт");

		jdbcClient
				.sql("""
				INSERT INTO classification_rule (
					budget_id, category_id, mcc, priority
				)
				VALUES (:budgetId, :categoryId, '4121', 10)
				""")
				.param("budgetId", budgetId)
				.param("categoryId", categoryId)
				.update();

		BankOperation operation = operationWithAccount(accountId);

		assertThat(importService.importOperations(userId, List.of(operation), YearMonth.of(2026, 12)))
				.isEqualTo(new BankImportService.Result(1, 0));

		var saved = jdbcClient.sql("""
				SELECT t.budget_id, t.category_id, cm.name AS method
				FROM transaction t
				JOIN classification_method cm
					ON cm.id = t.classification_method_id
				WHERE t.user_id = :userId
				""").param("userId", userId).query().singleRow();

		assertThat(saved)
				.containsEntry("budget_id", budgetId)
				.containsEntry("category_id", null)
				.containsEntry("method", "UNCLASSIFIED");

		assertThat(countOperations()).isEqualTo(1);
	}

	/** Проверяет, что правила чужого бюджета не применяются. */
	@Test
	void ignoresClassificationRulesOfAnotherUser() {
		int ownBudgetId = createBudget(userId);

		int foreignUserId = createUser();
		int foreignBudgetId = createBudget(foreignUserId);

		int foreignCategoryId = createCategory(foreignBudgetId, "Продукты");

		jdbcClient
				.sql("""
				INSERT INTO classification_rule (
					budget_id, category_id, mcc, priority
				)
				VALUES (:budgetId, :categoryId, '5411', 10)
				""")
				.param("budgetId", foreignBudgetId)
				.param("categoryId", foreignCategoryId)
				.update();

		BankOperation operation = operationWithAccount(accountId);

		assertThat(importService.importOperations(userId, List.of(operation), YearMonth.of(2026, 12)))
				.isEqualTo(new BankImportService.Result(1, 0));

		var saved = jdbcClient.sql("""
				SELECT t.budget_id, t.category_id, cm.name AS method
				FROM transaction t
				JOIN classification_method cm
					ON cm.id = t.classification_method_id
				WHERE t.user_id = :userId
				""").param("userId", userId).query().singleRow();

		assertThat(saved)
				.containsEntry("budget_id", ownBudgetId)
				.containsEntry("category_id", null)
				.containsEntry("method", "UNCLASSIFIED");

		assertThat(countOperations()).isEqualTo(1);
	}

	/** Операция, импортированная до создания бюджета, может получить категорию позднее. */
	@Test
	void assignsCategoryAfterBudgetCreation() {
		BankOperation operation = operationWithAccount(accountId);
		var month = YearMonth.of(2026, 12);
		assertThat(importService.importOperations(userId, List.of(operation), month))
				.isEqualTo(new BankImportService.Result(1, 0));

		int transactionId = jdbcClient
				.sql("SELECT transaction_id FROM transaction WHERE user_id = :userId")
				.param("userId", userId)
				.query(Integer.class)
				.single();

		int budgetId = createBudget(userId);
		int categoryId = createCategory(budgetId, "Продукты");
		assertThat(transactionRepository.updateCategory(userId, transactionId, categoryId))
				.isPresent();

		assertThat(importService.importOperations(userId, List.of(operation), month))
				.isEqualTo(new BankImportService.Result(0, 1));
		assertThat(jdbcClient.sql("""
				SELECT t.budget_id, t.category_id, cm.name AS method
				FROM transaction t
				JOIN classification_method cm ON cm.id = t.classification_method_id
				WHERE t.transaction_id = :id
				""").param("id", transactionId).query().singleRow())
				.containsEntry("budget_id", budgetId)
				.containsEntry("category_id", categoryId)
				.containsEntry("method", "MANUAL");
	}

	/** Назначение категории должно дождаться удаления, защищенного блокировкой бюджета. */
	@Test
	void waitsForCategoryDeletionBeforeManualAssignment() throws Exception {
		int budgetId = createBudget(userId);
		int categoryId = createCategory(budgetId, "Продукты");
		importService.importOperations(userId, List.of(operationWithAccount(accountId)), YearMonth.of(2026, 12));
		int transactionId = jdbcClient
				.sql("SELECT transaction_id FROM transaction WHERE user_id = :userId")
				.param("userId", userId)
				.query(Integer.class)
				.single();

		var tx = new TransactionTemplate(transactionManager);
		var secondPid = new CompletableFuture<Integer>();

		try (var executor = Executors.newSingleThreadExecutor()) {
			var attempt = tx.execute(status -> {
				// Та же блокировка, которую берет CategoryService из #14.
				jdbcClient
						.sql("SELECT budget_id FROM budget WHERE budget_id = :id FOR UPDATE")
						.param("id", budgetId)
						.query(Integer.class)
						.single();
				jdbcClient
						.sql("DELETE FROM category WHERE category_id = :id")
						.param("id", categoryId)
						.update();

				var future = executor.submit(() -> tx.execute(second -> {
					jdbcClient.sql("SET LOCAL lock_timeout = '15s'").update();
					secondPid.complete(jdbcClient
							.sql("SELECT pg_backend_pid()")
							.query(Integer.class)
							.single());
					return transactionRepository.updateCategory(userId, transactionId, categoryId);
				}));
				int pid = secondPid.orTimeout(5, TimeUnit.SECONDS).join();
				await().atMost(8, TimeUnit.SECONDS)
						.pollInSameThread()
						.until(() -> jdbcClient
								.sql("SELECT pg_backend_pid() = ANY(pg_blocking_pids(:pid))")
								.param("pid", pid)
								.query(Boolean.class)
								.single());
				return future;
			});
			assertThat(attempt.get(10, TimeUnit.SECONDS)).isEmpty();
		}

		assertThat(jdbcClient
						.sql("SELECT category_id FROM transaction WHERE transaction_id = :id")
						.param("id", transactionId)
						.query()
						.singleRow())
				.containsEntry("category_id", null);
	}

	/** Создаёт бюджет пользователя на тестовый месяц. */
	private int createBudget(int ownerId) {
		return jdbcClient.sql("""
				INSERT INTO budget (user_id, month, total_amount)
				VALUES (:userId, DATE '2026-12-01', 1000.00)
				RETURNING budget_id
				""").param("userId", ownerId).query(Integer.class).single();
	}

	/** Создаёт категорию указанного бюджета. */
	private int createCategory(int budgetId, String name) {
		return jdbcClient
				.sql("""
				INSERT INTO category (
					budget_id, name, limit_type_id, limit_value
				)
				VALUES (:budgetId, :name, 2, 100.00)
				RETURNING category_id
				""")
				.param("budgetId", budgetId)
				.param("name", name)
				.query(Integer.class)
				.single();
	}
}
