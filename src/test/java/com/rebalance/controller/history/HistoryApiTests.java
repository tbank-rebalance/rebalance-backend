package com.rebalance.controller.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.CreateCategoryRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateCategoryLimitsRequest;
import com.rebalance.dto.request.budget.UpdateCategoryRequest;
import com.rebalance.dto.request.goal.SaveGoalRequest;
import com.rebalance.dto.request.transaction.ClassificationRuleRequest;
import com.rebalance.dto.response.budget.BudgetResponse;
import com.rebalance.dto.response.history.HistoryResponse;
import com.rebalance.entity.user.User;
import com.rebalance.repository.user.UserRepository;
import com.rebalance.service.auth.JwtTokenService;
import com.rebalance.service.budget.BudgetService;
import com.rebalance.service.budget.CategoryService;
import com.rebalance.service.goal.GoalService;
import com.rebalance.service.history.HistoryService;
import com.rebalance.service.transaction.BankImportService;
import com.rebalance.service.transaction.ClassificationRuleService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Проверяет историю реальных изменений PostgreSQL и доступ к ней через JWT. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class HistoryApiTests {

	private static final String URL = "/api/history";
	private static final YearMonth MONTH = YearMonth.of(2026, 12);

	@Autowired
	private MockMvc mvc;

	@Autowired
	private ObjectMapper json;

	@Autowired
	private UserRepository users;

	@Autowired
	private JwtTokenService tokens;

	@Autowired
	private BudgetService budgets;

	@Autowired
	private CategoryService categories;

	@Autowired
	private ClassificationRuleService rules;

	@Autowired
	private BankImportService bank;

	@Autowired
	private GoalService goals;

	@Autowired
	private HistoryService history;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private Clock clock;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private User owner;
	private User other;

	@BeforeEach
	void setUp() {
		owner = createUser();
		other = createUser();
	}

	@AfterEach
	void cleanUp() {
		users.deleteById(owner.getId());
		users.deleteById(other.getId());
	}

	@Test
	void recordsBudgetBeforeAndAfterWithoutRepeatingUnchangedAmount() throws Exception {
		BudgetResponse budget = createBudget(owner);
		int budgetId = budget.budgetId().intValue();

		mvc.perform(put("/api/budgets/{id}", budgetId)
						.header(AUTHORIZATION, bearer(owner))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"totalAmount": 1200.00, "expectedVersion": 0}
								"""))
				.andExpect(status().isOk());

		// Устаревший запрос не создает историю, как и повтор той же суммы с актуальной версией.
		mvc.perform(put("/api/budgets/{id}", budgetId)
						.header(AUTHORIZATION, bearer(owner))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"totalAmount": 1300.00, "expectedVersion": 0}
								"""))
				.andExpect(status().isConflict());
		budgets.updateBudget(owner.getId(), budgetId, new UpdateBudgetRequest(amount("1200.00"), 1L));

		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].entityType").value("BUDGET"))
				.andExpect(jsonPath("$.items[0].entityId").value(budgetId))
				.andExpect(jsonPath("$.items[0].action").value("UPDATE"))
				.andExpect(jsonPath("$.items[0].oldValues.totalAmount").value(1000.00))
				.andExpect(jsonPath("$.items[0].newValues.totalAmount").value(1200.00))
				.andExpect(jsonPath("$.items[0].newValues.month").value("2026-12"))
				.andExpect(jsonPath("$.items[1].action").value("CREATE"))
				.andExpect(jsonPath("$.items[1].oldValues").doesNotExist())
				.andExpect(jsonPath("$.hasNext").value(false));
	}

	@Test
	void limitsHistoryToAuthenticatedOwnerAndPaginates() throws Exception {
		mvc.perform(get(URL)).andExpect(status().isUnauthorized());
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(other)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(0))
				.andExpect(jsonPath("$.message").value("История изменений пока пуста"));

		int budgetId = createBudget(owner).budgetId().intValue();
		budgets.updateBudget(owner.getId(), budgetId, new UpdateBudgetRequest(amount("1100"), 0L));
		int foreignId = createBudget(other).budgetId().intValue();

		// Произвольный userId в URL не заменяет владельца из JWT.
		var firstPage = mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner))
						.param("userId", other.getId().toString())
						.param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].entityId").value(budgetId))
				.andExpect(jsonPath("$.items[0].action").value("UPDATE"))
				.andExpect(jsonPath("$.hasNext").value(true))
				.andReturn();
		JsonNode cursor =
				json.readTree(firstPage.getResponse().getContentAsString()).get("nextCursor");
		var lastPage = mvc.perform(after(owner, cursor))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].entityId").value(budgetId))
				.andExpect(jsonPath("$.items[0].action").value("CREATE"))
				.andExpect(jsonPath("$.hasNext").value(false))
				.andExpect(jsonPath("$.nextCursor").doesNotExist())
				.andReturn();
		// Даже если клиент отправит позицию последней записи, возвращаем пустую страницу.
		JsonNode last = json.readTree(lastPage.getResponse().getContentAsString())
				.get("items")
				.get(0);
		mvc.perform(after(owner, last))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(0))
				.andExpect(jsonPath("$.message").value("На этой странице нет записей"));
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(other)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].entityId").value(foreignId));

		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)).param("size", "0"))
				.andExpect(status().isBadRequest());
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)).param("size", "101"))
				.andExpect(status().isBadRequest());
	}

	/** Новая запись не сдвигает следующую страницу; равные даты упорядочены по ID. */
	@Test
	void continuesFromCursorAfterNewEntryWithTiedTimestamps() throws Exception {
		int budgetId = createBudget(owner).budgetId().intValue();
		budgets.updateBudget(owner.getId(), budgetId, new UpdateBudgetRequest(amount("1100"), 0L));

		LocalDateTime timestamp = LocalDateTime.of(2000, 1, 1, 0, 0, 0, 123456000);
		jdbc.sql("""
				UPDATE change_history SET created_at = :createdAt WHERE user_id = :userId
				""")
				.param("createdAt", timestamp)
				.param("userId", owner.getId())
				.update();
		List<HistoryResponse> original = entries();
		assertThat(original).hasSize(2);
		assertThat(original.getFirst().historyId())
				.isGreaterThan(original.getLast().historyId());

		var firstPage = mvc.perform(
						get(URL).header(AUTHORIZATION, bearer(owner)).param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].historyId")
						.value(original.getFirst().historyId()))
				.andExpect(jsonPath("$.nextCursor.historyId")
						.value(original.getFirst().historyId()))
				.andExpect(jsonPath("$.hasNext").value(true))
				.andReturn();
		JsonNode cursor =
				json.readTree(firstPage.getResponse().getContentAsString()).get("nextCursor");
		assertThat(LocalDateTime.parse(cursor.get("createdAt").stringValue())).isEqualTo(timestamp);

		// Эту запись OFFSET включил бы в смещение и вернул бы первую запись повторно.
		budgets.updateBudget(owner.getId(), budgetId, new UpdateBudgetRequest(amount("1200"), 1L));
		int newHistoryId = entries().getFirst().historyId();
		assertThat(newHistoryId).isGreaterThan(original.getFirst().historyId());

		mvc.perform(after(owner, cursor))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].historyId")
						.value(original.getLast().historyId()))
				.andExpect(jsonPath("$.hasNext").value(false))
				.andExpect(jsonPath("$.nextCursor").doesNotExist());

		// При обновлении первой страницы новое изменение уже видно.
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)).param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].historyId").value(newHistoryId));
	}

	@Test
	void rejectsIncompleteAndInvalidCursor() throws Exception {
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)).param("beforeHistoryId", "1"))
				.andExpect(status().isBadRequest());
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)).param("beforeCreatedAt", "2026-12-01T00:00:00"))
				.andExpect(status().isBadRequest());

		for (String timestamp : List.of(
				"not-a-date",
				"2026-02-30T00:00:00",
				"0000-01-01T00:00:00",
				"+10000-01-01T00:00:00",
				"2026-12-01T00:00:00+04:00",
				"2026-12-01T00:00:00.123456789")) {
			mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner))
							.param("beforeHistoryId", "1")
							.param("beforeCreatedAt", timestamp))
					.andExpect(status().isBadRequest());
		}

		for (String id : List.of("0", "-1", "invalid")) {
			mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner))
							.param("beforeHistoryId", id)
							.param("beforeCreatedAt", "2026-12-01T00:00:00"))
					.andExpect(status().isBadRequest());
		}
	}

	@Test
	void recordsEveryChangedCategoryDuringRedistributionAndDeletion() {
		int budgetId = createBudget(owner).budgetId().intValue();
		int first = categories
				.createCategory(owner.getId(), budgetId, new CreateCategoryRequest("Продукты", 1, amount("100")))
				.categoryId()
				.intValue();
		int second = categories
				.createCategory(
						owner.getId(),
						budgetId,
						new CreateCategoryRequest("Транспорт", 1, amount("40"), Map.of(first, amount("60"))))
				.categoryId()
				.intValue();

		HistoryResponse firstRedistribution = latest(HistoryResponse.EntityType.CATEGORY, first);
		assertThat(firstRedistribution.action()).isEqualTo(HistoryResponse.Action.UPDATE);
		assertThat(firstRedistribution.oldValues().get("limitValue").decimalValue())
				.isEqualByComparingTo("100");
		assertThat(firstRedistribution.newValues().get("limitValue").decimalValue())
				.isEqualByComparingTo("60");

		categories.updateCategory(owner.getId(), budgetId, first, new UpdateCategoryRequest("Еда", 1, amount("60")));
		HistoryResponse rename = latest(HistoryResponse.EntityType.CATEGORY, first);
		assertThat(rename.oldValues().get("name").stringValue()).isEqualTo("Продукты");
		assertThat(rename.newValues().get("name").stringValue()).isEqualTo("Еда");

		var limits = new UpdateCategoryLimitsRequest(1, Map.of(first, amount("50"), second, amount("50")));
		categories.updateLimits(owner.getId(), budgetId, limits);
		assertThat(latest(HistoryResponse.EntityType.CATEGORY, first)
						.newValues()
						.get("limitValue")
						.decimalValue())
				.isEqualByComparingTo("50");
		assertThat(latest(HistoryResponse.EntityType.CATEGORY, second)
						.oldValues()
						.get("limitValue")
						.decimalValue())
				.isEqualByComparingTo("40");
		assertThat(latest(HistoryResponse.EntityType.CATEGORY, second)
						.newValues()
						.get("limitValue")
						.decimalValue())
				.isEqualByComparingTo("50");

		int before = entries().size();
		categories.updateLimits(owner.getId(), budgetId, limits);
		assertThatThrownBy(() -> categories.updateLimits(
						owner.getId(),
						budgetId,
						new UpdateCategoryLimitsRequest(1, Map.of(first, amount("20"), second, amount("20")))))
				.isInstanceOf(ResponseStatusException.class);
		assertThat(entries()).hasSize(before);

		categories.deleteCategoryWithRedistribution(
				owner.getId(), budgetId, second, new UpdateCategoryLimitsRequest(1, Map.of(first, amount("100"))));
		HistoryResponse deletion = latest(HistoryResponse.EntityType.CATEGORY, second);
		assertThat(deletion.action()).isEqualTo(HistoryResponse.Action.DELETE);
		assertThat(deletion.oldValues().get("name").stringValue()).isEqualTo("Транспорт");
		assertThat(deletion.newValues()).isNull();
		assertThat(latest(HistoryResponse.EntityType.CATEGORY, first)
						.newValues()
						.get("limitValue")
						.decimalValue())
				.isEqualByComparingTo("100");

		categories.updateLimits(
				owner.getId(), budgetId, new UpdateCategoryLimitsRequest(2, Map.of(first, amount("500"))));
		HistoryResponse typeChange = latest(HistoryResponse.EntityType.CATEGORY, first);
		assertThat(typeChange.oldValues().get("limitTypeId").intValue()).isEqualTo(1);
		assertThat(typeChange.newValues().get("limitTypeId").intValue()).isEqualTo(2);
		assertThat(typeChange.newValues().get("limitValue").decimalValue()).isEqualByComparingTo("500");
	}

	@Test
	void recordsImportAndManualAssignmentIncludingCategoryDeletion() throws Exception {
		int budgetId = createBudget(owner).budgetId().intValue();
		int first = createAmountCategory(budgetId, "Продукты");
		int second = createAmountCategory(budgetId, "Другое");
		rules.createRule(owner.getId(), budgetId, new ClassificationRuleRequest(first, null, "5411", null, 0, true));
		BankOperation operation = operation("purchase", createAccount(), "25.00");

		assertThat(bank.importOperations(owner.getId(), List.of(operation)))
				.isEqualTo(new BankImportService.Result(1, 0));
		HistoryResponse imported = transactionEntries().getFirst();
		assertThat(imported.action()).isEqualTo(HistoryResponse.Action.IMPORT);
		assertThat(imported.oldValues()).isNull();
		assertThat(imported.newValues().get("categoryId").intValue()).isEqualTo(first);
		assertThat(imported.newValues().get("classificationMethodId").intValue())
				.isEqualTo(1);
		assertThat(imported.newValues().has("externalTransactionId")).isFalse();
		int transactionId = imported.entityId();

		for (int i = 0; i < 2; i++) {
			mvc.perform(put("/transactions/{id}/category", transactionId)
							.header(AUTHORIZATION, bearer(owner))
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"categoryId": %d}
									""".formatted(second)))
					.andExpect(status().isOk());
		}
		assertThat(bank.importOperations(owner.getId(), List.of(operation)))
				.isEqualTo(new BankImportService.Result(0, 1));
		assertThat(transactionEntries()).hasSize(2);
		HistoryResponse assignment = transactionEntries().getFirst();
		assertThat(assignment.action()).isEqualTo(HistoryResponse.Action.UPDATE);
		assertThat(assignment.oldValues().get("categoryId").intValue()).isEqualTo(first);
		assertThat(assignment.newValues().get("categoryId").intValue()).isEqualTo(second);
		assertThat(assignment.newValues().get("classificationMethodId").intValue())
				.isEqualTo(2);

		categories.deleteCategory(owner.getId(), budgetId, second);
		assertThat(transactionEntries()).hasSize(3);
		HistoryResponse cleared = transactionEntries().getFirst();
		assertThat(cleared.oldValues().get("categoryId").intValue()).isEqualTo(second);
		assertThat(cleared.newValues().get("categoryId").isNull()).isTrue();
	}

	@Test
	void rollsBackHistoryTogetherWithFinancialChanges() {
		int accountId = createAccount();
		assertThatThrownBy(() -> bank.importOperations(
						owner.getId(),
						List.of(operation("a-valid", accountId, "10.00"), operation("z-invalid", accountId, "-1.00"))))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(transactionEntries()).isEmpty();
		assertThat(jdbc.sql("SELECT count(*) FROM transaction WHERE user_id = :userId")
						.param("userId", owner.getId())
						.query(Long.class)
						.single())
				.isZero();

		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			createBudget(owner);
			assertThat(entries()).hasSize(1);
			status.setRollbackOnly();
		});
		assertThat(entries()).isEmpty();
		assertThat(budgets.existsBudget(owner.getId(), MONTH)).isFalse();
	}

	@Test
	void concurrentDuplicateImportProducesOneHistoryEntry() throws Exception {
		createBudget(owner);
		BankOperation operation = operation("same", createAccount(), "15.00");
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> importAfterStart(ready, start, operation));
			var second = executor.submit(() -> importAfterStart(ready, start, operation));
			boolean bothReady = ready.await(10, TimeUnit.SECONDS);
			start.countDown();
			assertThat(bothReady).isTrue();
			assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(new BankImportService.Result(1, 0), new BankImportService.Result(0, 1));
		}
		assertThat(transactionEntries()).hasSize(1);
		assertThat(transactionEntries().getFirst().action()).isEqualTo(HistoryResponse.Action.IMPORT);
	}

	@Test
	void recordsGoalContributionOnceWithoutExposingIdempotencyKey() {
		int goalId = goals.create(
						owner.getId(),
						new SaveGoalRequest(
								"Резерв", amount("1000"), LocalDate.now(clock).plusMonths(1)))
				.goalId();
		String key = UUID.randomUUID().toString();
		goals.contribute(owner.getId(), goalId, key, amount("100"));
		goals.contribute(owner.getId(), goalId, key, amount("100"));

		List<HistoryResponse> contributions = entries().stream()
				.filter(entry -> entry.entityType() == HistoryResponse.EntityType.GOAL_CONTRIBUTION)
				.toList();
		assertThat(contributions).hasSize(1);
		HistoryResponse contribution = contributions.getFirst();
		assertThat(contribution.action()).isEqualTo(HistoryResponse.Action.CONTRIBUTION);
		assertThat(contribution.newValues().get("goalId").intValue()).isEqualTo(goalId);
		assertThat(contribution.newValues().get("amount").decimalValue()).isEqualByComparingTo("100");
		assertThat(contribution.newValues().has("idempotencyKey")).isFalse();

		HistoryResponse balance = latest(HistoryResponse.EntityType.GOAL, goalId);
		assertThat(balance.oldValues().get("currentAmount").decimalValue()).isEqualByComparingTo("0");
		assertThat(balance.newValues().get("currentAmount").decimalValue()).isEqualByComparingTo("100");
		goals.delete(owner.getId(), goalId);
		assertThat(latest(HistoryResponse.EntityType.GOAL, goalId).action()).isEqualTo(HistoryResponse.Action.DELETE);
	}

	@Test
	void deletingUserRemovesHistoryWithoutCreatingOrphanRecords() {
		User removed = createUser();
		try {
			int budgetId = createBudget(removed).budgetId().intValue();
			categories.createCategory(removed.getId(), budgetId, new CreateCategoryRequest("Резерв", 2, amount("100")));
			assertThat(history.findHistory(removed.getId(), null, 20).items()).hasSize(2);
		} finally {
			users.deleteById(removed.getId());
		}

		assertThat(history.findHistory(removed.getId(), null, 20).items()).isEmpty();
	}

	/** Передает возвращенный сервером курсор без изменения времени или ID. */
	private MockHttpServletRequestBuilder after(User user, JsonNode cursor) {
		return get(URL).header(AUTHORIZATION, bearer(user))
				.param("size", "1")
				.param("beforeCreatedAt", cursor.get("createdAt").stringValue())
				.param("beforeHistoryId", String.valueOf(cursor.get("historyId").intValue()));
	}

	private BankImportService.Result importAfterStart(
			CountDownLatch ready, CountDownLatch start, BankOperation operation) throws InterruptedException {
		ready.countDown();
		if (!start.await(10, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Не получен сигнал запуска");
		}
		return bank.importOperations(owner.getId(), List.of(operation));
	}

	private User createUser() {
		return users.saveAndFlush(new User(UUID.randomUUID() + "@example.com", "test-hash", null, null));
	}

	private String bearer(User user) {
		return "Bearer " + tokens.issue(user);
	}

	private BudgetResponse createBudget(User user) {
		return budgets.createBudget(user.getId(), new CreateBudgetRequest(MONTH, amount("1000")));
	}

	private int createAmountCategory(int budgetId, String name) {
		return categories
				.createCategory(owner.getId(), budgetId, new CreateCategoryRequest(name, 2, amount("100")))
				.categoryId()
				.intValue();
	}

	private int createAccount() {
		return jdbc.sql("""
				INSERT INTO bank_account (user_id, currency) VALUES (:userId, 'RUB')
				RETURNING account_id
				""").param("userId", owner.getId()).query(Integer.class).single();
	}

	private List<HistoryResponse> entries() {
		return history.findHistory(owner.getId(), null, 100).items();
	}

	private List<HistoryResponse> transactionEntries() {
		return entries().stream()
				.filter(entry -> entry.entityType() == HistoryResponse.EntityType.TRANSACTION)
				.toList();
	}

	private HistoryResponse latest(HistoryResponse.EntityType type, int entityId) {
		return entries().stream()
				.filter(entry -> entry.entityType() == type && entry.entityId() == entityId)
				.findFirst()
				.orElseThrow();
	}

	private static BankOperation operation(String id, int accountId, String value) {
		return new BankOperation(
				id,
				amount(value),
				BankOperation.Type.PURCHASE,
				LocalDateTime.of(2026, 12, 10, 12, 0),
				accountId,
				null,
				"Магазин",
				"5411",
				null);
	}

	private static BigDecimal amount(String value) {
		return new BigDecimal(value);
	}
}
