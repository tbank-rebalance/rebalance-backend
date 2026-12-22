package com.rebalance.controller.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateCategoryLimitsRequest;
import com.rebalance.dto.request.budget.UpdateCategoryRequest;
import com.rebalance.entity.user.User;
import com.rebalance.repository.user.UserRepository;
import com.rebalance.service.auth.JwtTokenService;
import com.rebalance.service.budget.BudgetService;
import com.rebalance.service.budget.CategoryService;
import com.rebalance.service.notification.NotificationPushSender;
import com.rebalance.service.notification.NotificationService;
import com.rebalance.service.transaction.BankImportService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Проверяет сохранение и доставку уведомлений на PostgreSQL с реальной JWT-аутентификацией. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class NotificationApiTests {

	private static final String URL = "/api/notifications";

	@Autowired
	private NotificationService service;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private UserRepository users;

	@Autowired
	private JwtTokenService tokens;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private BankImportService bank;

	@Autowired
	private BudgetService budgets;

	@Autowired
	private CategoryService categories;

	@MockitoBean
	private NotificationPushSender push;

	private User owner;
	private User other;
	private int budgetId;
	private int categoryId;

	@BeforeEach
	void setUp() {
		reset(push);
		owner = users.saveAndFlush(new User(UUID.randomUUID() + "@example.com", "test-hash", null, null));
		other = users.saveAndFlush(new User(UUID.randomUUID() + "@example.com", "test-hash", null, null));
		budgetId = createBudget(owner.getId(), "2026-12-01");
		categoryId = createCategory(budgetId);
	}

	@AfterEach
	void cleanUp() {
		users.deleteById(owner.getId());
		users.deleteById(other.getId());
	}

	@Test
	void savesEachThresholdOnceAndAllowsNewBudgetMonth() {
		assertThat(check(799)).isZero();
		assertThat(check(800)).isEqualTo(1);
		assertThat(check(999)).isZero();
		assertThat(check(1000)).isEqualTo(1);
		assertThat(check(100)).isZero();
		assertThat(check(1200)).isZero();
		assertThat(service.findNotifications(owner.getId(), 0, 20).items())
				.extracting(item -> item.thresholdPercent())
				.containsExactlyInAnyOrder(80, 100);
		assertThat(service.findNotifications(owner.getId(), 0, 20).items()).allMatch(item -> item.pushSentAt() != null);
		verify(push, times(2)).send(eq(owner.getId()), any());

		int nextBudget = createBudget(owner.getId(), "2027-01-01");
		int nextCategory = createCategory(nextBudget);
		assertThat(service.checkCategoryLimit(
						owner.getId(), nextBudget, nextCategory, BigDecimal.valueOf(800), BigDecimal.valueOf(1000)))
				.isEqualTo(1);
		assertThat(service.findNotifications(owner.getId(), 0, 20).items()).hasSize(3);
	}

	@Test
	void protectsNotificationCenterAndMarksReadIdempotently() throws Exception {
		check(1000);
		assertThat(service.checkCategoryLimit(
						other.getId(), budgetId, categoryId, BigDecimal.valueOf(1000), BigDecimal.valueOf(1000)))
				.isZero();
		int id = service.findNotifications(owner.getId(), 0, 20)
				.items()
				.getFirst()
				.notificationId();

		mvc.perform(get(URL)).andExpect(status().isUnauthorized());
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner))
						.param("size", "1")
						.param("userId", other.getId().toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].notificationId").value(id))
				.andExpect(jsonPath("$.items[0].read").value(false))
				.andExpect(jsonPath("$.hasNext").value(true));
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner))
						.param("page", "1")
						.param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.hasNext").value(false));
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)).param("size", "101"))
				.andExpect(status().isBadRequest());
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(other)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items").isEmpty());
		mvc.perform(put(URL + "/{id}/read", id).header(AUTHORIZATION, bearer(other)))
				.andExpect(status().isNotFound());
		mvc.perform(put(URL + "/{id}/read", 0).header(AUTHORIZATION, bearer(owner)))
				.andExpect(status().isBadRequest());
		assertThat(service.findNotifications(owner.getId(), 0, 20)
						.items()
						.getFirst()
						.read())
				.isFalse();
		for (int i = 0; i < 2; i++) {
			mvc.perform(put(URL + "/{id}/read", id).header(AUTHORIZATION, bearer(owner)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.read").value(true));
		}
	}

	@Test
	void keepsNotificationWhenPushFailsAndDoesNotSendAgainOnRepeatedCheck() throws Exception {
		doThrow(new IllegalStateException("push unavailable")).when(push).send(eq(owner.getId()), any());
		assertThat(check(800)).isEqualTo(1);
		assertThat(check(800)).isZero();
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].thresholdPercent").value(80));
		assertThat(service.findNotifications(owner.getId(), 0, 20)
						.items()
						.getFirst()
						.pushSentAt())
				.isNull();
		verify(push).send(eq(owner.getId()), any());
	}

	@Test
	void doesNotSendPushWhenTransactionRollsBack() {
		var transaction = new TransactionTemplate(transactionManager);
		transaction.executeWithoutResult(status -> {
			assertThat(check(1000)).isEqualTo(2);
			verifyNoInteractions(push);
			status.setRollbackOnly();
		});
		assertThat(service.findNotifications(owner.getId(), 0, 20).items()).isEmpty();
		verifyNoInteractions(push);
	}

	@Test
	void preventsDuplicateNotificationsWhenChecksRunConcurrently() throws Exception {
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> awaitAndCheck(ready, start));
			var second = executor.submit(() -> awaitAndCheck(ready, start));
			try {
				assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			} finally {
				start.countDown();
			}
			assertThat(first.get(15, TimeUnit.SECONDS) + second.get(15, TimeUnit.SECONDS))
					.isEqualTo(2);
		}
		assertThat(service.findNotifications(owner.getId(), 0, 20).items()).hasSize(2);
		verify(push, times(2)).send(eq(owner.getId()), any());
	}

	/** Импорт проверяет фактические расходы, а ошибка доставки не ломает сохранение. */
	@Test
	void createsNotificationsFromImportedRubExpenses() throws Exception {
		int rub = createAccount("RUB");
		int usd = createAccount("USD");
		int second = createAccount("RUB");
		createRule(categoryId);
		doThrow(new IllegalStateException("push unavailable")).when(push).send(eq(owner.getId()), any());

		bank.importOperations(owner.getId(), List.of(purchase("first", 799, rub)));
		assertThresholds();
		bank.importOperations(
				owner.getId(),
				List.of(
						purchase("foreign", 999, usd),
						new BankOperation(
								"transfer",
								BigDecimal.valueOf(999),
								BankOperation.Type.TRANSFER,
								operationDate(),
								rub,
								second,
								null,
								null,
								null),
						new BankOperation(
								"topup",
								BigDecimal.valueOf(999),
								BankOperation.Type.TOP_UP,
								operationDate(),
								null,
								rub,
								null,
								null,
								null)));
		assertThresholds();

		var eighty = purchase("eighty", 1, rub);
		assertThat(bank.importOperations(owner.getId(), List.of(eighty)).importedCount())
				.isEqualTo(1);
		assertThresholds(80);
		var hundred = purchase("hundred", 200, rub);
		bank.importOperations(owner.getId(), List.of(hundred));
		assertThresholds(80, 100);
		bank.importOperations(owner.getId(), List.of(refund("refund", 100, rub)));
		bank.importOperations(owner.getId(), List.of(purchase("again", 100, rub)));
		assertThat(bank.importOperations(owner.getId(), List.of(eighty, hundred))
						.skippedCount())
				.isEqualTo(2);
		assertThresholds(80, 100);
		assertThat(service.findNotifications(owner.getId(), 0, 20).items()).allMatch(item -> item.pushSentAt() == null);
		verify(push, times(2)).send(eq(owner.getId()), any());
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(2));
	}

	/** Переназначение возврата увеличивает расходы прежней категории. */
	@Test
	void checksSourceAndDestinationAfterManualAssignment() throws Exception {
		jdbc.update("UPDATE category SET limit_value = 500 WHERE category_id = ?", categoryId);
		int otherCategory = jdbc.queryForObject("""
				INSERT INTO category (budget_id, name, limit_type_id, limit_value)
				VALUES (?, 'Транспорт', 2, 500) RETURNING category_id
				""", Integer.class, budgetId);
		int rub = createAccount("RUB");
		createRule(categoryId);
		bank.importOperations(owner.getId(), List.of(purchase("purchase", 550, rub), refund("refund", 200, rub)));
		assertThresholds(); // Итог пакета — 350, а не промежуточный расход 550.
		assign("refund", otherCategory);
		assertThresholds(80, 100);
		assertThat(service.findNotifications(owner.getId(), 0, 20).items())
				.allMatch(item -> item.categoryId() == categoryId);

		bank.importOperations(
				owner.getId(),
				List.of(new BankOperation(
						"uncategorized",
						BigDecimal.valueOf(600),
						BankOperation.Type.PURCHASE,
						operationDate(),
						rub,
						null,
						null,
						null,
						null)));
		assertThresholds(80, 100);
		assign("uncategorized", otherCategory);
		assertThresholds(80, 80, 100);
		assertThat(service.findNotifications(owner.getId(), 0, 20).items())
				.anyMatch(item -> item.categoryId() == otherCategory && item.thresholdPercent() == 80);
	}

	/** Уменьшение денежного и затем процентного лимита повторно использует расчет аналитики. */
	@Test
	void createsNotificationsAfterCategoryAndBudgetChanges() {
		int rub = createAccount("RUB");
		createRule(categoryId);
		bank.importOperations(owner.getId(), List.of(purchase("purchase", 400, rub)));
		assertThresholds();
		categories.updateCategory(
				owner.getId(), budgetId, categoryId, new UpdateCategoryRequest("Продукты", 2, BigDecimal.valueOf(500)));
		assertThresholds(80);
		categories.updateLimits(
				owner.getId(),
				budgetId,
				new UpdateCategoryLimitsRequest(1, Map.of(categoryId, BigDecimal.valueOf(100))));
		assertThresholds(80);
		long version = budgets.getBudgetById(owner.getId(), budgetId).version();
		budgets.updateBudget(owner.getId(), budgetId, new UpdateBudgetRequest(BigDecimal.valueOf(400), version));
		assertThresholds(80, 100);
	}

	/** Перераспределение лимитов само может вызвать уведомление без нового импорта. */
	@Test
	void checksRedistributedLimits() {
		int rub = createAccount("RUB");
		createRule(categoryId);
		bank.importOperations(owner.getId(), List.of(purchase("purchase", 400, rub)));
		assertThresholds();
		categories.updateLimits(
				owner.getId(),
				budgetId,
				new UpdateCategoryLimitsRequest(2, Map.of(categoryId, BigDecimal.valueOf(400))));
		assertThresholds(80, 100);
	}

	/** Два независимых пакета по 40% не могут вместе пропустить порог 80%. */
	@Test
	void concurrentImportsDetectCombinedThreshold() throws Exception {
		int rub = createAccount("RUB");
		createRule(categoryId);
		var transaction = new TransactionTemplate(transactionManager);
		var firstPid = new CompletableFuture<Integer>();
		var secondPid = new CompletableFuture<Integer>();
		CountDownLatch firstImported = new CountDownLatch(1);
		CountDownLatch allowCommit = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> transaction.execute(status -> {
				firstPid.complete(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
				int imported = bank.importOperations(owner.getId(), List.of(purchase("first", 400, rub)))
						.importedCount();
				firstImported.countDown();
				try {
					if (!allowCommit.await(20, TimeUnit.SECONDS)) {
						throw new IllegalStateException("Не получено разрешение на фиксацию");
					}
				} catch (InterruptedException exception) {
					Thread.currentThread().interrupt();
					throw new IllegalStateException("Ожидание прервано", exception);
				}
				return imported;
			}));
			try {
				assertThat(firstImported.await(10, TimeUnit.SECONDS)).isTrue();
				var second = executor.submit(() -> transaction.execute(status -> {
					jdbc.execute("SET LOCAL lock_timeout = '15s'");
					secondPid.complete(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
					return bank.importOperations(owner.getId(), List.of(purchase("second", 400, rub)))
							.importedCount();
				}));
				int waiting = secondPid.get(5, TimeUnit.SECONDS);
				int holding = firstPid.get(5, TimeUnit.SECONDS);
				await().atMost(8, TimeUnit.SECONDS)
						.until(() -> jdbc.queryForObject(
								"SELECT ? = ANY(pg_blocking_pids(?))", Boolean.class, holding, waiting));
				assertThresholds();
				allowCommit.countDown();
				assertThat(first.get(15, TimeUnit.SECONDS) + second.get(15, TimeUnit.SECONDS))
						.isEqualTo(2);
			} finally {
				allowCommit.countDown();
			}
		}
		assertThresholds(80);
		verify(push).send(eq(owner.getId()), any());
	}

	/** Откат импорта отменяет и уведомления, и отправку push. */
	@Test
	void rollsBackNotificationsTogetherWithActualExpenses() {
		int rub = createAccount("RUB");
		createRule(categoryId);
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			bank.importOperations(owner.getId(), List.of(purchase("rollback", 1000, rub)));
			assertThresholds(80, 100);
			verifyNoInteractions(push);
			status.setRollbackOnly();
		});
		assertThresholds();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM transaction WHERE user_id = ?", Long.class, owner.getId()))
				.isZero();
		verifyNoInteractions(push);
	}

	private void assertThresholds(Integer... thresholds) {
		assertThat(service.findNotifications(owner.getId(), 0, 20).items())
				.extracting(item -> item.thresholdPercent())
				.containsExactlyInAnyOrder(thresholds);
	}

	private int createAccount(String currency) {
		return jdbc.queryForObject("""
				INSERT INTO bank_account (user_id, currency) VALUES (?, ?) RETURNING account_id
				""", Integer.class, owner.getId(), currency);
	}

	private void createRule(int id) {
		jdbc.update("""
				INSERT INTO classification_rule (budget_id, category_id, mcc, priority)
				VALUES (?, ?, '5411', 10)
				""", budgetId, id);
	}

	private static LocalDateTime operationDate() {
		return LocalDateTime.of(2026, 12, 15, 12, 0);
	}

	private static BankOperation purchase(String id, int amount, int account) {
		return new BankOperation(
				id,
				BigDecimal.valueOf(amount),
				BankOperation.Type.PURCHASE,
				operationDate(),
				account,
				null,
				"Магазин",
				"5411",
				null);
	}

	private static BankOperation refund(String id, int amount, int account) {
		return new BankOperation(
				id,
				BigDecimal.valueOf(amount),
				BankOperation.Type.REFUND,
				operationDate(),
				null,
				account,
				"Магазин",
				"5411",
				null);
	}

	private void assign(String externalId, int id) throws Exception {
		int transactionId = jdbc.queryForObject(
				"SELECT transaction_id FROM transaction WHERE user_id = ? AND external_transaction_id = ?",
				Integer.class,
				owner.getId(),
				externalId);
		mvc.perform(put("/transactions/{id}/category", transactionId)
						.header(AUTHORIZATION, bearer(owner))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":%d}".formatted(id)))
				.andExpect(status().isOk());
	}

	private int awaitAndCheck(CountDownLatch ready, CountDownLatch start) throws InterruptedException {
		ready.countDown();
		if (!start.await(5, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Не получен сигнал запуска");
		}
		return check(1000);
	}

	private int check(int spent) {
		return service.checkCategoryLimit(
				owner.getId(), budgetId, categoryId, BigDecimal.valueOf(spent), BigDecimal.valueOf(1000));
	}

	private int createBudget(int userId, String month) {
		return jdbc.queryForObject("""
				INSERT INTO budget (user_id, month, total_amount)
				VALUES (?, CAST(? AS date), 1000) RETURNING budget_id
				""", Integer.class, userId, month);
	}

	private int createCategory(int id) {
		return jdbc.queryForObject("""
				INSERT INTO category (budget_id, name, limit_type_id, limit_value)
				VALUES (?, 'Продукты', 2, 1000) RETURNING category_id
				""", Integer.class, id);
	}

	private String bearer(User user) {
		return "Bearer " + tokens.issue(user);
	}
}
