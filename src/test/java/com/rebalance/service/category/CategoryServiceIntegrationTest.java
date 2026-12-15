package com.rebalance.service.category;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.common.exception.ConflictException;
import com.rebalance.dto.request.category.CreateCategoryRequest;
import com.rebalance.dto.request.category.UpdateCategoryLimitsRequest;
import com.rebalance.dto.request.category.UpdateCategoryRequest;
import com.rebalance.dto.response.category.CategoryResponse;
import com.rebalance.entity.category.LimitType;
import com.rebalance.repository.category.CategoryRepository;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Интеграционные тесты управления категориями расходов. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CategoryServiceIntegrationTest {

	@Autowired
	private CategoryService categoryService;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private Integer userId;
	private Integer budgetId;

	@BeforeEach
	void setUp() {
		userId = jdbcTemplate.queryForObject("""
				INSERT INTO "user" (email, password_hash)
				VALUES (?, ?)
				RETURNING user_id
				""", Integer.class, UUID.randomUUID() + "@test.ru", "test-password-hash");

		budgetId = jdbcTemplate.queryForObject("""
				INSERT INTO budget (user_id, month, total_amount)
				VALUES (?, DATE '2026-12-01', 100000.00)
				RETURNING budget_id
				""", Integer.class, userId);
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("""
				DELETE FROM "user"
				WHERE user_id = ?
				""", userId);
	}

	@Test
	void shouldSaveCategoryInDatabase() {
		CategoryResponse response = createAmountCategory("Продукты", "20000.00");

		var category = categoryRepository.findById(response.id()).orElseThrow();

		assertEquals(budgetId, category.getBudgetId());
		assertEquals("Продукты", category.getName());
		assertEquals(new BigDecimal("20000.00"), category.getLimitValue());

		assertNotNull(category.getCreatedAt());
	}

	@Test
	void shouldRejectDuplicateCategoryName() {
		createAmountCategory("Продукты", "20000.00");

		assertThrows(ConflictException.class, () -> createAmountCategory("продукты", "10000.00"));

		assertEquals(1, categoryRepository.findAllByBudgetId(budgetId).size());
	}

	@Test
	void shouldRollbackInvalidCategoryUpdate() {
		CategoryResponse category = createAmountCategory("Продукты", "40000.00");

		createAmountCategory("Жильё", "50000.00");

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class,
				() -> categoryService.updateCategory(
						userId,
						budgetId,
						category.id(),
						new UpdateCategoryRequest("Питание", new BigDecimal("60000.00"))));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		var saved = categoryRepository.findById(category.id()).orElseThrow();

		assertEquals("Продукты", saved.getName());
		assertEquals(new BigDecimal("40000.00"), saved.getLimitValue());
	}

	@Test
	void shouldRedistributePercentLimits() {
		CategoryResponse first = categoryService.createCategory(
				userId, budgetId, new CreateCategoryRequest("Продукты", LimitType.PERCENT, new BigDecimal("100.00")));

		CategoryResponse second = categoryService.createPercentCategory(
				userId,
				budgetId,
				new CreateCategoryRequest("Транспорт", LimitType.PERCENT, new BigDecimal("40.00")),
				Map.of(first.id(), new BigDecimal("60.00")));

		categoryService.updateLimits(
				userId,
				budgetId,
				new UpdateCategoryLimitsRequest(
						LimitType.PERCENT,
						Map.of(
								first.id(), new BigDecimal("70.00"),
								second.id(), new BigDecimal("30.00"))));

		CategoryResponse updatedFirst = categoryService.getCategory(userId, budgetId, first.id());

		CategoryResponse updatedSecond = categoryService.getCategory(userId, budgetId, second.id());

		assertEquals(new BigDecimal("70000.00"), updatedFirst.calculatedAmount());

		assertEquals(new BigDecimal("30000.00"), updatedSecond.calculatedAmount());

		assertEquals(new BigDecimal("100.00"), categoryRepository.sumLimits(budgetId, LimitType.PERCENT.getId()));
	}

	@Test
	void shouldKeepTransactionAfterCategoryDeletion() {
		CategoryResponse category = createAmountCategory("Продукты", "20000.00");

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
				VALUES (?, ?, ?, 1500.00, 1, 2, 2, CURRENT_TIMESTAMP)
				RETURNING transaction_id
				""", Integer.class, userId, budgetId, category.id());

		categoryService.deleteCategory(userId, budgetId, category.id());

		assertFalse(categoryRepository.existsById(category.id()));

		Integer savedCategoryId = jdbcTemplate.queryForObject("""
				SELECT category_id
				FROM transaction
				WHERE transaction_id = ?
				""", Integer.class, transactionId);

		assertNull(savedCategoryId);

		BigDecimal amount = jdbcTemplate.queryForObject("""
				SELECT amount
				FROM transaction
				WHERE transaction_id = ?
				""", BigDecimal.class, transactionId);

		assertEquals(new BigDecimal("1500.00"), amount);
	}

	@Test
	void shouldCalculateTotalAmountLimits() {
		assertEquals(
				0,
				categoryRepository.sumLimits(budgetId, LimitType.AMOUNT.getId()).compareTo(BigDecimal.ZERO));

		createAmountCategory("Продукты", "20000.00");
		createAmountCategory("Жильё", "30000.00");

		BigDecimal sum = categoryRepository.sumLimits(budgetId, LimitType.AMOUNT.getId());

		assertEquals(new BigDecimal("50000.00"), sum);

		assertDoesNotThrow(() -> categoryService.validateBudgetAmount(budgetId, new BigDecimal("50000.00")));

		assertThrows(
				ResponseStatusException.class,
				() -> categoryService.validateBudgetAmount(budgetId, new BigDecimal("40000.00")));
	}

	/** Создание категории с денежным лимитом. */
	private CategoryResponse createAmountCategory(String name, String amount) {

		return categoryService.createCategory(
				userId, budgetId, new CreateCategoryRequest(name, LimitType.AMOUNT, new BigDecimal(amount)));
	}
}
