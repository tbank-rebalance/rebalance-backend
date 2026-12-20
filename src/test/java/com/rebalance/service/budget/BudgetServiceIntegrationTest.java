package com.rebalance.service.budget;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.common.exception.ConflictException;
import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.response.budget.BudgetResponse;
import com.rebalance.entity.budget.Budget;
import com.rebalance.repository.budget.BudgetRepository;

/*Интеграционные тесты управления месячными бюджетами*/
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class BudgetServiceIntegrationTest {
	private static final YearMonth MONTH = YearMonth.of(2026, 12);
	private static final BigDecimal INITIAL_AMOUNT = new BigDecimal("50000.00");
	private static final BigDecimal UPDATED_AMOUNT = new BigDecimal("75000.00");

	@Autowired
	private BudgetService budgetService;

	@Autowired
	private BudgetRepository budgetRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private Integer userId;
	private Integer otherUserId;

	@BeforeEach
	void setUp() {
		userId = createTestUser();
		otherUserId = createTestUser();
	}

	@AfterEach
	void tearDown() {
		deleteTestUser(userId);
		deleteTestUser(otherUserId);
	}

	@Test
	void shouldCreateAndPersistBudget() {
		assertFalse(budgetService.existsBudget(userId, MONTH));
		BudgetResponse created = createBudget(userId);
		assertNotNull(created.id());
		assertNotNull(created.createdAt());
		assertNull(created.updatedAt());
		Budget saved = budgetRepository.findById(created.id()).orElseThrow();
		assertEquals(userId, saved.getUserId());
		assertEquals(MONTH, saved.getMonth());
		assertEquals(INITIAL_AMOUNT, saved.getTotalAmount());
		assertTrue(budgetService.existsBudget(userId, MONTH));
		assertEquals(created.id(), budgetService.getBudgetByMonth(userId, MONTH).id());
	}

	@Test
	void shouldRejectDuplicateBudget() {
		createBudget(userId);
		assertThrows(ConflictException.class, () -> createBudget(userId));
		assertEquals(1L, countUserBudgets(userId));
	}

	@Test
	void shouldEnforceUniqueConstraintInDatabase() {
		createBudget(userId);
		Budget duplicate = new Budget(userId, MONTH, INITIAL_AMOUNT);
		assertThrows(DataIntegrityViolationException.class, () -> budgetRepository.saveAndFlush(duplicate));
		assertEquals(1L, countUserBudgets(userId));
	}

	@Test
	void shouldAllowDifferentUsersToCreateBudgetForSameMonth() {
		BudgetResponse first = createBudget(userId);
		BudgetResponse second = createBudget(otherUserId);

		assertFalse(first.id().equals(second.id()));

		assertEquals(MONTH, first.month());
		assertEquals(MONTH, second.month());

		assertEquals(1L, countUserBudgets(userId));
		assertEquals(1L, countUserBudgets(otherUserId));
	}

	@Test
	void shouldUpdateAndPersistBudgetAmount() {
		BudgetResponse created = createBudget(userId);

		BudgetResponse before = budgetService.getBudgetById(userId, created.id());

		BudgetResponse updated =
				budgetService.updateBudget(userId, created.id(), new UpdateBudgetRequest(UPDATED_AMOUNT));

		assertEquals(created.id(), updated.id());
		assertEquals(MONTH, updated.month());
		assertEquals(UPDATED_AMOUNT, updated.totalAmount());
		assertEquals(before.createdAt(), updated.createdAt());
		assertNotNull(updated.updatedAt());

		Budget saved = budgetRepository.findById(created.id()).orElseThrow();

		assertEquals(UPDATED_AMOUNT, saved.getTotalAmount());
		assertEquals(userId, saved.getUserId());
		assertEquals(MONTH, saved.getMonth());
		assertNotNull(saved.getUpdatedAt());
	}

	@Test
	void shouldRejectAccessToAnotherUsersBudget() {
		BudgetResponse created = createBudget(userId);

		assertThrows(ResourceNotFoundException.class, () -> budgetService.getBudgetById(otherUserId, created.id()));

		assertThrows(ResourceNotFoundException.class, () -> budgetService.getBudgetByMonth(otherUserId, MONTH));

		assertFalse(budgetService.existsBudget(otherUserId, MONTH));
	}

	@Test
	void shouldRejectUpdateOfAnotherUsersBudget() {
		BudgetResponse created = createBudget(userId);

		assertThrows(
				ResourceNotFoundException.class,
				() -> budgetService.updateBudget(otherUserId, created.id(), new UpdateBudgetRequest(UPDATED_AMOUNT)));

		BudgetResponse saved = budgetService.getBudgetById(userId, created.id());

		assertEquals(INITIAL_AMOUNT, saved.totalAmount());
		assertNull(saved.updatedAt());
	}

	@Test
	void shouldPreventConcurrentDuplicateBudgets() throws Exception {
		CountDownLatch start = new CountDownLatch(1);

		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {

			Future<Boolean> first = executor.submit(() -> tryCreateConcurrentBudget(start));

			Future<Boolean> second = executor.submit(() -> tryCreateConcurrentBudget(start));

			try {
				start.countDown();

				boolean firstCreated = first.get(30, TimeUnit.SECONDS);

				boolean secondCreated = second.get(30, TimeUnit.SECONDS);

				assertTrue(firstCreated ^ secondCreated);
				assertEquals(1L, countUserBudgets(userId));
			} finally {
				start.countDown();
				executor.shutdownNow();
			}
		}
	}

	/*Выполняет конкурентную попытку создания бюджета*/
	private boolean tryCreateConcurrentBudget(CountDownLatch start) throws InterruptedException {

		if (!start.await(10, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Превышено время ожидания запуска теста");
		}

		try {
			createBudget(userId);
			return true;
		} catch (ConflictException ex) {
			return false;
		}
	}

	/*Создаёт бюджет с тестовыми параметрами*/
	private BudgetResponse createBudget(Integer ownerId) {
		return budgetService.createBudget(ownerId, new CreateBudgetRequest(MONTH, INITIAL_AMOUNT));
	}

	/*Создаёт тестового пользователя в базе данных*/
	private Integer createTestUser() {
		return jdbcTemplate.queryForObject(
				"""
				INSERT INTO "user" (email, password_hash)
				VALUES (?, ?)
				RETURNING user_id
				""", Integer.class, UUID.randomUUID() + "@test.example", "test-password-hash");
	}

	/*Удаляет тестового пользователя и связанные бюджеты*/
	private void deleteTestUser(Integer ownerId) {
		if (ownerId != null) {
			jdbcTemplate.update("""
					DELETE FROM "user"
					WHERE user_id = ?
					""", ownerId);
		}
	}

	/*Возвращает количество бюджетов пользователя*/
	private long countUserBudgets(Integer ownerId) {
		Long count = jdbcTemplate.queryForObject("""
				SELECT COUNT(*)
				FROM budget
				WHERE user_id = ?
				""", Long.class, ownerId);

		return count == null ? 0L : count;
	}
}
