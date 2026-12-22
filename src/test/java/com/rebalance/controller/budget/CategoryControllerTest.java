package com.rebalance.controller.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.response.budget.CategoryResponse;
import com.rebalance.repository.transaction.TransactionRepository;
import com.rebalance.service.budget.BudgetService;
import com.rebalance.service.budget.CategoryService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Интеграционные тесты API категорий расходов */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class CategoryControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private CategoryService categoryService;

	@Autowired
	private BudgetService budgetService;

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private Integer userId;
	private Integer otherUserId;
	private Integer budgetId;

	private static final String BASE_URL = "/api/budgets/{budgetId}/categories";

	@BeforeEach
	void setUp() {
		userId = createUser();
		otherUserId = createUser();

		budgetId = jdbcTemplate.queryForObject("""
				INSERT INTO budget (user_id, month, total_amount)
				VALUES (?, DATE '2026-12-01', 1000.00)
				RETURNING budget_id
				""", Integer.class, userId);
	}

	@AfterEach
	void tearDown() {
		deleteUserData(userId);
		deleteUserData(otherUserId);
	}

	/** Проверяет создание категории и уникальность названия */
	@Test
	void createsCategoryAndRejectsDuplicate() throws Exception {
		sendJson(post(BASE_URL, budgetId), userId, """
				{
					"name": "Продукты",
					"limitTypeId": 2,
					"limitValue": 500.00
				}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.categoryId").exists())
				.andExpect(jsonPath("$.name").value("Продукты"))
				.andExpect(jsonPath("$.limitTypeId").value(2))
				.andExpect(jsonPath("$.limitAmount").value(500.00));

		sendJson(post(BASE_URL, budgetId), userId, """
				{
					"name": " продукты ",
					"limitTypeId": 2,
					"limitValue": 100.00
				}
				""").andExpect(status().isConflict());

		assertThat(countCategories()).isEqualTo(1);
	}

	/** Проверяет изменение и получение категории */
	@Test
	void updatesAndReturnsCategory() throws Exception {
		int categoryId = createCategory("Продукты", 2, "500.00");

		sendJson(put(BASE_URL + "/{categoryId}", budgetId, categoryId), userId, """
				{
					"name": "Питание",
					"limitTypeId": 2,
					"limitValue": 600.00
				}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Питание"))
				.andExpect(jsonPath("$.limitValue").value(600.00));

		send(get(BASE_URL + "/{categoryId}", budgetId, categoryId), userId)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Питание"))
				.andExpect(jsonPath("$.limitAmount").value(600.00));

		send(get(BASE_URL, budgetId), userId)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1));
	}

	/** Проверяет ограничение суммы денежных лимитов */
	@Test
	void rejectsAmountLimitsAboveBudget() throws Exception {
		createCategory("Продукты", 2, "800.00");

		sendJson(post(BASE_URL, budgetId), userId, """
				{
					"name": "Транспорт",
					"limitTypeId": 2,
					"limitValue": 300.00
				}
				""").andExpect(status().isBadRequest());

		assertThat(countCategories()).isEqualTo(1);
	}

	/** Проверяет сумму процентов и перераспределение лимитов */
	@Test
	void validatesAndRedistributesPercentLimits() throws Exception {
		int firstId = createCategory("Продукты", 1, "100.00");

		// Добавление 40% без перераспределения дает 140%
		sendJson(post(BASE_URL, budgetId), userId, """
				{
					"name": "Транспорт",
					"limitTypeId": 1,
					"limitValue": 40.00
				}
				""").andExpect(status().isBadRequest());

		assertThat(countCategories()).isEqualTo(1);
		assertThat(getLimitValue(firstId)).isEqualByComparingTo("100.00");

		// Корректное распределение: 60% + 40%
		sendJson(post(BASE_URL, budgetId), userId, """
				{
					"name": "Транспорт",
					"limitTypeId": 1,
					"limitValue": 40.00,
					"limits": {
						"%d": 60.00
					}
				}
				""".formatted(firstId))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.limitAmount").value(400.00));

		int secondId = findCategoryId("Транспорт");

		assertThat(countCategories()).isEqualTo(2);
		assertThat(getLimitValue(firstId)).isEqualByComparingTo("60.00");

		// Некорректное перераспределение: 50% + 40% = 90%
		sendJson(put(BASE_URL + "/limits", budgetId), userId, """
				{
					"limitTypeId": 1,
					"limits": {
						"%d": 50.00,
						"%d": 40.00
					}
				}
				""".formatted(firstId, secondId))
				.andExpect(status().isBadRequest());

		// После отказа первоначальные лимиты сохранены
		assertThat(getLimitValue(firstId)).isEqualByComparingTo("60.00");
		assertThat(getLimitValue(secondId)).isEqualByComparingTo("40.00");
	}

	/** Проверяет запрет неявного перевода денежных лимитов в проценты */
	@Test
	void rejectsImplicitConversionOfAmountLimits() throws Exception {
		int categoryId = createCategory("Аренда", 2, "500.00");

		sendJson(post(BASE_URL, budgetId), userId, """
				{
					"name": "Продукты",
					"limitTypeId": 1,
					"limitValue": 40.00,
					"limits": {
						"%d": 60.00
					}
				}
				""".formatted(categoryId)).andExpect(status().isBadRequest());

		assertThat(countCategories()).isEqualTo(1);
		assertThat(getLimitValue(categoryId)).isEqualByComparingTo("500.00");

		Integer limitTypeId = jdbcTemplate.queryForObject("""
				SELECT limit_type_id
				FROM category
				WHERE category_id = ?
				""", Integer.class, categoryId);

		assertThat(limitTypeId).isEqualTo(2);
	}

	/** Проверяет явное изменение типа лимитов */
	@Test
	void allowsExplicitConversionOfLimitType() throws Exception {
		int firstId = createCategory("Продукты", 2, "500.00");
		int secondId = createCategory("Транспорт", 2, "300.00");

		sendJson(put(BASE_URL + "/limits", budgetId), userId, """
				{
					"limitTypeId": 1,
					"limits": {
						"%d": 60.00,
						"%d": 40.00
					}
				}
				""".formatted(firstId, secondId))
				.andExpect(status().isOk());

		send(get(BASE_URL + "/{categoryId}", budgetId, firstId), userId)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.limitTypeId").value(1))
				.andExpect(jsonPath("$.limitValue").value(60.00))
				.andExpect(jsonPath("$.limitAmount").value(600.00));
	}

	/** Проверяет распределение копеек между процентными категориями */
	@Test
	void distributesRoundingRemainderCorrectly() throws Exception {
		jdbcTemplate.update("""
				UPDATE budget SET total_amount = 0.01
				WHERE budget_id = ?
				""", budgetId);

		int firstId = createCategory("Продукты", 1, "100.00");

		sendJson(post(BASE_URL, budgetId), userId, """
				{
					"name": "Транспорт",
					"limitTypeId": 1,
					"limitValue": 50.00,
					"limits": {
						"%d": 50.00
					}
				}
				""".formatted(firstId)).andExpect(status().isCreated());

		int secondId = findCategoryId("Транспорт");

		var first = categoryService.getCategory(userId, budgetId, firstId);

		var second = categoryService.getCategory(userId, budgetId, secondId);

		assertThat(first.limitAmount()).isEqualByComparingTo("0.01");

		assertThat(second.limitAmount()).isEqualByComparingTo("0.00");

		assertThat(first.limitAmount().add(second.limitAmount())).isEqualByComparingTo("0.01");
	}

	/** Проверяет удаление категории без удаления связанных транзакций */
	@Test
	void deletesCategoryAndPreservesTransactions() throws Exception {
		int categoryId = createCategory("Продукты", 2, "500.00");

		Integer transactionId = jdbcTemplate.queryForObject("""
				INSERT INTO transaction (
					user_id,
					budget_id,
					category_id,
					amount,
					transaction_type_id,
					source_id,
					classification_method_id,
					transaction_date
				)
				VALUES (?, ?, ?, 100.00, 1, 1, 1, CURRENT_TIMESTAMP)
				RETURNING transaction_id
				""", Integer.class, userId, budgetId, categoryId);

		send(delete(BASE_URL + "/{categoryId}", budgetId, categoryId), userId).andExpect(status().isNoContent());

		assertThat(countCategories()).isZero();

		Integer savedCategoryId = jdbcTemplate.queryForObject("""
				SELECT category_id
				FROM transaction
				WHERE transaction_id = ?
				""", Integer.class, transactionId);

		assertThat(savedCategoryId).isNull();

		BigDecimal amount = jdbcTemplate.queryForObject("""
				SELECT amount
				FROM transaction
				WHERE transaction_id = ?
				""", BigDecimal.class, transactionId);

		assertThat(amount).isEqualByComparingTo("100.00");
	}

	/** Проверяет удаление процентной категории с перераспределением */
	@Test
	void deletesPercentCategoryWithRedistribution() throws Exception {
		int firstId = createCategory("Продукты", 1, "100.00");

		sendJson(post(BASE_URL, budgetId), userId, """
				{
					"name": "Транспорт",
					"limitTypeId": 1,
					"limitValue": 40.00,
					"limits": {
						"%d": 60.00
					}
				}
				""".formatted(firstId)).andExpect(status().isCreated());

		int secondId = findCategoryId("Транспорт");

		// Обычное удаление нарушило бы сумму 100%
		send(delete(BASE_URL + "/{categoryId}", budgetId, secondId), userId).andExpect(status().isBadRequest());

		// Удаление с перераспределением сохраняет корректную сумму
		sendJson(post(BASE_URL + "/{categoryId}/delete-with-redistribution", budgetId, secondId), userId, """
				{
					"limitTypeId": 1,
					"limits": {
						"%d": 100.00
					}
				}
				""".formatted(
								firstId))
				.andExpect(status().isNoContent());

		assertThat(countCategories()).isEqualTo(1);
		assertThat(getLimitValue(firstId)).isEqualByComparingTo("100.00");
	}

	/** Проверяет запрет доступа к категориям чужого бюджета */
	@Test
	void rejectsAccessToForeignBudget() throws Exception {
		int categoryId = createCategory("Продукты", 2, "500.00");

		send(get(BASE_URL, budgetId).param("userId", userId.toString()), otherUserId)
				.andExpect(status().isNotFound());

		sendJson(post(BASE_URL, budgetId), otherUserId, """
				{
					"name": "Транспорт",
					"limitTypeId": 2,
					"limitValue": 100.00
				}
				""").andExpect(status().isNotFound());

		sendJson(put(BASE_URL + "/{categoryId}", budgetId, categoryId), otherUserId, """
				{
					"name": "Чужая категория",
					"limitTypeId": 2,
					"limitValue": 100.00
				}
				""")
				.andExpect(status().isNotFound());

		send(delete(BASE_URL + "/{categoryId}", budgetId, categoryId), otherUserId)
				.andExpect(status().isNotFound());

		assertThat(countCategories()).isEqualTo(1);
		assertThat(getLimitValue(categoryId)).isEqualByComparingTo("500.00");
	}

	/** Проверяет обязательность авторизации */
	@Test
	void rejectsUnauthenticatedRequest() throws Exception {
		mockMvc.perform(get(BASE_URL, budgetId)).andExpect(status().isUnauthorized());

		mockMvc.perform(get(BASE_URL, budgetId).header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
				.andExpect(status().isUnauthorized());
	}

	/** Проверяет правило изменения общей суммы бюджета */
	@Test
	void rejectsBudgetAmountBelowCategoryLimits() throws Exception {
		createCategory("Продукты", 2, "500.00");
		createCategory("Транспорт", 2, "300.00");

		assertThatThrownBy(() -> budgetService.updateBudget(
						userId, budgetId, new UpdateBudgetRequest(new BigDecimal("600.00"), 0L)))
				.isInstanceOf(ResponseStatusException.class);

		BigDecimal budgetAmount = jdbcTemplate.queryForObject("""
				SELECT total_amount
				FROM budget
				WHERE budget_id = ?
				""", BigDecimal.class, budgetId);

		assertThat(budgetAmount).isEqualByComparingTo("1000.00");
	}

	// Вспомогательные методы

	private Integer createUser() {
		return jdbcTemplate.queryForObject("""
				INSERT INTO "user" (email, password_hash)
				VALUES (?, 'unused')
				RETURNING user_id
				""", Integer.class, UUID.randomUUID() + "@example.com");
	}

	private int createCategory(String name, int limitTypeId, String limitValue) throws Exception {

		sendJson(post(BASE_URL, budgetId), userId, """
				{
					"name": "%s",
					"limitTypeId": %d,
					"limitValue": %s
				}
				""".formatted(name, limitTypeId, limitValue))
				.andExpect(status().isCreated());

		return findCategoryId(name);
	}

	private Integer findCategoryId(String name) {
		return jdbcTemplate.queryForObject("""
				SELECT category_id
				FROM category
				WHERE budget_id = ? AND name = ?
				""", Integer.class, budgetId, name);
	}

	private Integer countCategories() {
		return jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM category
				WHERE budget_id = ?
				""", Integer.class, budgetId);
	}

	private BigDecimal getLimitValue(Integer categoryId) {
		return jdbcTemplate.queryForObject("""
				SELECT limit_value
				FROM category
				WHERE category_id = ?
				""", BigDecimal.class, categoryId);
	}

	private ResultActions send(MockHttpServletRequestBuilder request, Integer userId) throws Exception {

		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken(userId)));
	}

	private ResultActions sendJson(MockHttpServletRequestBuilder request, Integer userId, String body)
			throws Exception {

		return send(request.contentType(MediaType.APPLICATION_JSON).content(body), userId);
	}

	private String createToken(Integer userId) {
		Instant now = Instant.now();

		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer("rebalance")
				.subject(userId.toString())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(300))
				.build();

		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();

		return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	private void deleteUserData(Integer id) {
		if (id == null) {
			return;
		}

		jdbcTemplate.update("DELETE FROM transaction WHERE user_id = ?", id);

		jdbcTemplate.update("""
				DELETE FROM category
				WHERE budget_id IN (
					SELECT budget_id FROM budget WHERE user_id = ?
				)
				""", id);

		jdbcTemplate.update("DELETE FROM budget WHERE user_id = ?", id);

		jdbcTemplate.update("DELETE FROM \"user\" WHERE user_id = ?", id);
	}

	/** Проверяет группировку расходов, учёт возвратов и пустых категорий. */
	@Test
	void calculatesExpensesForAllCategories() throws Exception {
		int foodId = createCategory("Продукты", 2, "300.00");
		int transportId = createCategory("Транспорт", 2, "300.00");
		int entertainmentId = createCategory("Развлечения", 2, "300.00");

		insertTransaction(foodId, "200.00", 1);
		insertTransaction(foodId, "50.00", 2);
		insertTransaction(transportId, "70.00", 1);

		List<CategoryResponse> categories = categoryService.getCategories(userId, budgetId);

		assertThat(categories).hasSize(3);

		assertCategoryExpenses(categories, foodId, "150.00", "150.00");
		assertCategoryExpenses(categories, transportId, "70.00", "230.00");
		assertCategoryExpenses(categories, entertainmentId, "0.00", "300.00");
	}

	/** Проверяет, что чтение дождется фиксации изменения расходов и увидит целостный снимок. */
	@Test
	void returnsConsistentExpensesDuringCategoryChange() throws Exception {
		int firstCategoryId = createCategory("Продукты", 2, "500.00");
		int secondCategoryId = createCategory("Транспорт", 2, "500.00");
		int transactionId = insertTransaction(firstCategoryId, "200.00", 1);

		List<CategoryResponse> beforeCommit = categoryService.getCategories(userId, budgetId);
		assertCategoryExpenses(beforeCommit, firstCategoryId, "200.00", "300.00");
		assertCategoryExpenses(beforeCommit, secondCategoryId, "0.00", "500.00");
		assertThat(totalSpent(beforeCommit)).isEqualByComparingTo("200.00");

		CountDownLatch categoryChanged = new CountDownLatch(1);
		CountDownLatch allowCommit = new CountDownLatch(1);
		var writerPid = new CompletableFuture<Integer>();
		var readerPid = new CompletableFuture<Integer>();
		TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

		try (var executor = Executors.newFixedThreadPool(2)) {
			var writer = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
				writerPid.complete(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
				assertThat(transactionRepository.updateCategory(userId, transactionId, secondCategoryId))
						.isPresent();
				categoryChanged.countDown();
				await(allowCommit);
			}));

			try {
				assertThat(categoryChanged.await(10, TimeUnit.SECONDS)).isTrue();
				var reader = executor.submit(() -> transactionTemplate.execute(status -> {
					jdbcTemplate.execute("SET LOCAL lock_timeout = '15s'");
					readerPid.complete(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
					return categoryService.getCategories(userId, budgetId);
				}));
				int reading = readerPid.get(5, TimeUnit.SECONDS);
				int writing = writerPid.get(5, TimeUnit.SECONDS);
				// Порог и расходы защищены FOR UPDATE; чтение с FOR SHARE ждет COMMIT.
				org.awaitility.Awaitility.await()
						.atMost(8, TimeUnit.SECONDS)
						.until(() -> jdbcTemplate.queryForObject(
								"SELECT ? = ANY(pg_blocking_pids(?))", Boolean.class, writing, reading));
				assertThat(reader.isDone()).isFalse();
				allowCommit.countDown();
				writer.get(10, TimeUnit.SECONDS);
				List<CategoryResponse> afterCommit = reader.get(10, TimeUnit.SECONDS);
				assertCategoryExpenses(afterCommit, firstCategoryId, "0.00", "500.00");
				assertCategoryExpenses(afterCommit, secondCategoryId, "200.00", "300.00");
				assertThat(totalSpent(afterCommit)).isEqualByComparingTo("200.00");
			} finally {
				allowCommit.countDown();
			}
		}
	}

	/** Создаёт операцию для проверки фактических расходов. */
	private int insertTransaction(int categoryId, String amount, int transactionTypeId) {

		return jdbcTemplate.queryForObject(
				"""
				INSERT INTO transaction (
					user_id,
					budget_id,
					category_id,
					amount,
					transaction_type_id,
					source_id,
					classification_method_id,
					transaction_date
				)
				VALUES (?, ?, ?, ?, ?, 2, 2, '2026-12-15 12:00:00')
				RETURNING transaction_id
				""", Integer.class, userId, budgetId, categoryId, new BigDecimal(amount), transactionTypeId);
	}

	/** Проверяет расходы и остаток указанной категории. */
	private void assertCategoryExpenses(
			List<CategoryResponse> categories, int categoryId, String spent, String remaining) {

		CategoryResponse category = categories.stream()
				.filter(item -> item.categoryId().equals((long) categoryId))
				.findFirst()
				.orElseThrow();

		assertThat(category.spentAmount()).isEqualByComparingTo(spent);

		assertThat(category.remainingAmount()).isEqualByComparingTo(remaining);
	}

	/** Рассчитывает общую сумму расходов всех категорий. */
	private BigDecimal totalSpent(List<CategoryResponse> categories) {
		return categories.stream().map(CategoryResponse::spentAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	/** Ожидает разрешения на продолжение выполнения транзакции. */
	private void await(CountDownLatch latch) {
		try {
			if (!latch.await(20, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Не получен сигнал продолжения транзакции");
			}
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();

			throw new IllegalStateException("Ожидание транзакции прервано", exception);
		}
	}
}
