package com.rebalance.service.budget;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rebalance.common.exception.ConflictException;
import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.domain.budget.BudgetContext;
import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.response.budget.BudgetResponse;
import com.rebalance.entity.budget.Budget;
import com.rebalance.repository.budget.BudgetRepository;
import com.rebalance.repository.user.UserRepository;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

/** Unit-тесты бизнес-логики управления бюджетом. */
@ExtendWith(MockitoExtension.class)
class BudgetServiceTest {
	private static final Integer USER_ID = 1;
	private static final Integer OTHER_USER_ID = 2;
	private static final Integer BUDGET_ID = 15;
	private static final YearMonth MONTH = YearMonth.of(2026, 12);
	private static final BigDecimal INITIAL_AMOUNT = new BigDecimal("50000.00");
	private static final BigDecimal UPDATED_AMOUNT = new BigDecimal("75000.00");
	private static ValidatorFactory validatorFactory;

	@Mock
	private BudgetRepository budgetRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private BudgetExpenseService expenses;

	@Mock
	private BudgetChangeService changes;

	private BudgetService budgetService;

	@BeforeAll
	static void initializeValidator() {
		validatorFactory = Validation.buildDefaultValidatorFactory();
	}

	@AfterAll
	static void closeValidator() {
		validatorFactory.close();
	}

	@BeforeEach
	void setUp() {
		budgetService =
				new BudgetService(budgetRepository, validatorFactory.getValidator(), userRepository, expenses, changes);
	}

	// Создание бюджета

	@Test
	void shouldCreateBudget() {
		when(expenses.summarize(new BudgetContext(USER_ID, BUDGET_ID, MONTH, INITIAL_AMOUNT)))
				.thenReturn(new BudgetExpenseService.BudgetSummary(BigDecimal.ZERO, List.of()));
		mockExistingUser(USER_ID);

		when(budgetRepository.existsByUserIdAndMonth(USER_ID, MONTH.atDay(1))).thenReturn(false);

		when(budgetRepository.saveAndFlush(any(Budget.class))).thenAnswer(invocation -> {
			Budget budget = invocation.getArgument(0);
			ReflectionTestUtils.setField(budget, "id", BUDGET_ID);
			return budget;
		});

		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, INITIAL_AMOUNT);

		BudgetResponse response = budgetService.createBudget(USER_ID, request);

		assertEquals(MONTH, response.month());
		assertEquals(INITIAL_AMOUNT, response.totalAmount());
		assertEquals(0L, response.version());

		ArgumentCaptor<Budget> captor = ArgumentCaptor.forClass(Budget.class);

		verify(budgetRepository).saveAndFlush(captor.capture());

		Budget savedBudget = captor.getValue();

		assertEquals(USER_ID, savedBudget.getUserId());
		assertEquals(MONTH, savedBudget.getMonth());
		assertEquals(INITIAL_AMOUNT, savedBudget.getTotalAmount());
		verifyNoInteractions(changes);
	}

	@Test
	void shouldRejectDuplicateBudget() {
		mockExistingUser(USER_ID);

		when(budgetRepository.existsByUserIdAndMonth(USER_ID, MONTH.atDay(1))).thenReturn(true);

		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, INITIAL_AMOUNT);

		assertThrows(ConflictException.class, () -> budgetService.createBudget(USER_ID, request));

		verify(budgetRepository, never()).saveAndFlush(any(Budget.class));
	}

	@Test
	void shouldRejectDuplicateBudgetDuringDatabaseInsert() {
		mockExistingUser(USER_ID);

		when(budgetRepository.existsByUserIdAndMonth(USER_ID, MONTH.atDay(1))).thenReturn(false);

		ConstraintViolationException cause = new ConstraintViolationException(
				"Duplicate budget", new SQLException("Duplicate key", "23505"), "uq_budget_user_month");

		when(budgetRepository.saveAndFlush(any(Budget.class)))
				.thenThrow(new DataIntegrityViolationException("Unique constraint violation", cause));

		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, INITIAL_AMOUNT);

		assertThrows(ConflictException.class, () -> budgetService.createBudget(USER_ID, request));
	}

	@Test
	void shouldNotConvertUnrelatedDatabaseErrorToConflict() {
		mockExistingUser(USER_ID);

		when(budgetRepository.existsByUserIdAndMonth(USER_ID, MONTH.atDay(1))).thenReturn(false);

		when(budgetRepository.saveAndFlush(any(Budget.class)))
				.thenThrow(new DataIntegrityViolationException("Unrelated database error"));

		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, INITIAL_AMOUNT);

		assertThrows(DataIntegrityViolationException.class, () -> budgetService.createBudget(USER_ID, request));
	}

	@ParameterizedTest
	@ValueSource(strings = {"-100", "100.123", "10000000000"})
	void shouldRejectInvalidCreateAmount(String amount) {
		mockExistingUser(USER_ID);

		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, new BigDecimal(amount));

		ResponseStatusException exception =
				assertThrows(ResponseStatusException.class, () -> budgetService.createBudget(USER_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verifyNoInteractions(budgetRepository);
	}

	@Test
	void shouldRejectCreateRequestWithoutMonth() {
		mockExistingUser(USER_ID);

		CreateBudgetRequest request = new CreateBudgetRequest(null, INITIAL_AMOUNT);

		ResponseStatusException exception =
				assertThrows(ResponseStatusException.class, () -> budgetService.createBudget(USER_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verifyNoInteractions(budgetRepository);
	}

	@Test
	void shouldRejectCreateRequestWithoutAmount() {
		mockExistingUser(USER_ID);

		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, null);

		ResponseStatusException exception =
				assertThrows(ResponseStatusException.class, () -> budgetService.createBudget(USER_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verifyNoInteractions(budgetRepository);
	}

	@Test
	void shouldRejectNullCreateRequest() {
		mockExistingUser(USER_ID);

		ResponseStatusException exception =
				assertThrows(ResponseStatusException.class, () -> budgetService.createBudget(USER_ID, null));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verifyNoInteractions(budgetRepository);
	}

	// Проверка существования бюджета

	@Test
	void shouldReturnTrueWhenBudgetExists() {
		mockExistingUser(USER_ID);

		when(budgetRepository.existsByUserIdAndMonth(USER_ID, MONTH.atDay(1))).thenReturn(true);

		assertTrue(budgetService.existsBudget(USER_ID, MONTH));
	}

	@Test
	void shouldReturnFalseWhenBudgetDoesNotExist() {
		mockExistingUser(USER_ID);

		when(budgetRepository.existsByUserIdAndMonth(USER_ID, MONTH.atDay(1))).thenReturn(false);

		assertFalse(budgetService.existsBudget(USER_ID, MONTH));
	}

	// Получение бюджета

	@Test
	void shouldGetOwnBudgetById() {
		when(expenses.summarize(new BudgetContext(USER_ID, BUDGET_ID, MONTH, INITIAL_AMOUNT)))
				.thenReturn(new BudgetExpenseService.BudgetSummary(BigDecimal.ZERO, List.of()));
		mockExistingUser(USER_ID);

		Budget budget = createTestBudget();

		when(budgetRepository.findByIdAndUserId(BUDGET_ID, USER_ID)).thenReturn(Optional.of(budget));

		BudgetResponse response = budgetService.getBudgetById(USER_ID, BUDGET_ID);

		assertEquals(MONTH, response.month());
		assertEquals(INITIAL_AMOUNT, response.totalAmount());
		assertEquals(budget.getVersion(), response.version());
	}

	@Test
	void shouldGetOwnBudgetByMonth() {
		when(expenses.summarize(new BudgetContext(USER_ID, BUDGET_ID, MONTH, INITIAL_AMOUNT)))
				.thenReturn(new BudgetExpenseService.BudgetSummary(BigDecimal.ZERO, List.of()));
		mockExistingUser(USER_ID);

		when(budgetRepository.findByUserIdAndMonth(USER_ID, MONTH.atDay(1)))
				.thenReturn(Optional.of(createTestBudget()));

		BudgetResponse response = budgetService.getBudgetByMonth(USER_ID, MONTH);

		assertEquals(MONTH, response.month());
		assertEquals(INITIAL_AMOUNT, response.totalAmount());
		assertEquals(0L, response.version());
	}

	@Test
	void shouldRejectAccessToNonexistentBudget() {
		mockExistingUser(USER_ID);

		when(budgetRepository.findByIdAndUserId(BUDGET_ID, USER_ID)).thenReturn(Optional.empty());

		assertThrows(ResourceNotFoundException.class, () -> budgetService.getBudgetById(USER_ID, BUDGET_ID));
	}

	@Test
	void shouldRejectAccessToAnotherUsersBudget() {
		mockExistingUser(OTHER_USER_ID);

		when(budgetRepository.findByIdAndUserId(BUDGET_ID, OTHER_USER_ID)).thenReturn(Optional.empty());

		assertThrows(ResourceNotFoundException.class, () -> budgetService.getBudgetById(OTHER_USER_ID, BUDGET_ID));

		verify(budgetRepository, never()).findById(any());
	}

	@Test
	void shouldRejectAccessToNonexistentBudgetMonth() {
		mockExistingUser(USER_ID);

		when(budgetRepository.findByUserIdAndMonth(USER_ID, MONTH.atDay(1))).thenReturn(Optional.empty());

		assertThrows(ResourceNotFoundException.class, () -> budgetService.getBudgetByMonth(USER_ID, MONTH));
	}

	// Изменение бюджета

	@Test
	void shouldUpdateBudgetAmount() {
		when(changes.afterChange(new BudgetContext(USER_ID, BUDGET_ID, MONTH, UPDATED_AMOUNT)))
				.thenReturn(new BudgetExpenseService.BudgetSummary(BigDecimal.ZERO, List.of()));
		mockExistingUser(USER_ID);

		Budget budget = createTestBudget();

		when(budgetRepository.findForUpdate(BUDGET_ID, USER_ID)).thenReturn(Optional.of(budget));

		when(budgetRepository.saveAndFlush(budget)).thenReturn(budget);

		UpdateBudgetRequest request = new UpdateBudgetRequest(UPDATED_AMOUNT, budget.getVersion());

		BudgetResponse response = budgetService.updateBudget(USER_ID, BUDGET_ID, request);

		assertEquals(UPDATED_AMOUNT, response.totalAmount());
		assertEquals(UPDATED_AMOUNT, budget.getTotalAmount());
		assertEquals(USER_ID, budget.getUserId());
		assertEquals(MONTH, budget.getMonth());

		verify(budgetRepository).saveAndFlush(budget);
		verify(expenses).validateBudgetAmount(BUDGET_ID, UPDATED_AMOUNT);
		verify(changes).afterChange(new BudgetContext(USER_ID, BUDGET_ID, MONTH, UPDATED_AMOUNT));
	}

	@Test
	void shouldNotSaveBudgetWhenAmountHasNotChanged() {
		when(expenses.summarize(new BudgetContext(USER_ID, BUDGET_ID, MONTH, INITIAL_AMOUNT)))
				.thenReturn(new BudgetExpenseService.BudgetSummary(BigDecimal.ZERO, List.of()));
		mockExistingUser(USER_ID);

		Budget budget = createTestBudget();

		when(budgetRepository.findForUpdate(BUDGET_ID, USER_ID)).thenReturn(Optional.of(budget));

		UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal("50000.0"), budget.getVersion());

		BudgetResponse response = budgetService.updateBudget(USER_ID, BUDGET_ID, request);

		assertEquals(INITIAL_AMOUNT, response.totalAmount());
		assertEquals(budget.getVersion(), response.version());
		verifyNoInteractions(changes);

		verify(budgetRepository, never()).saveAndFlush(any(Budget.class));
	}

	@ParameterizedTest
	@ValueSource(strings = {"-100", "100.123", "10000000000"})
	void shouldRejectInvalidUpdateAmount(String amount) {
		mockExistingUser(USER_ID);

		Budget budget = createTestBudget();

		when(budgetRepository.findForUpdate(BUDGET_ID, USER_ID)).thenReturn(Optional.of(budget));

		UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal(amount), budget.getVersion());

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class, () -> budgetService.updateBudget(USER_ID, BUDGET_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
		assertEquals(INITIAL_AMOUNT, budget.getTotalAmount());

		verify(budgetRepository, never()).saveAndFlush(any(Budget.class));
	}

	@Test
	void shouldRejectUpdateWithoutAmount() {
		mockExistingUser(USER_ID);

		when(budgetRepository.findForUpdate(BUDGET_ID, USER_ID)).thenReturn(Optional.of(createTestBudget()));

		UpdateBudgetRequest request = new UpdateBudgetRequest(null, 0L);

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class, () -> budgetService.updateBudget(USER_ID, BUDGET_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verify(budgetRepository, never()).saveAndFlush(any(Budget.class));
	}

	@Test
	void shouldRejectUpdateWithoutVersion() {
		mockExistingUser(USER_ID);

		when(budgetRepository.findForUpdate(BUDGET_ID, USER_ID)).thenReturn(Optional.of(createTestBudget()));

		UpdateBudgetRequest request = new UpdateBudgetRequest(UPDATED_AMOUNT, null);

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class, () -> budgetService.updateBudget(USER_ID, BUDGET_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verify(budgetRepository, never()).saveAndFlush(any(Budget.class));
	}

	@Test
	void shouldRejectUpdateOfAnotherUsersBudget() {
		mockExistingUser(OTHER_USER_ID);

		when(budgetRepository.findForUpdate(BUDGET_ID, OTHER_USER_ID)).thenReturn(Optional.empty());

		UpdateBudgetRequest request = new UpdateBudgetRequest(UPDATED_AMOUNT, 0L);

		assertThrows(
				ResourceNotFoundException.class, () -> budgetService.updateBudget(OTHER_USER_ID, BUDGET_ID, request));

		verify(budgetRepository, never()).saveAndFlush(any(Budget.class));
	}

	@Test
	void shouldRejectUpdateOfNonexistentBudget() {
		mockExistingUser(USER_ID);

		when(budgetRepository.findForUpdate(BUDGET_ID, USER_ID)).thenReturn(Optional.empty());

		UpdateBudgetRequest request = new UpdateBudgetRequest(UPDATED_AMOUNT, 0L);

		assertThrows(ResourceNotFoundException.class, () -> budgetService.updateBudget(USER_ID, BUDGET_ID, request));

		verify(budgetRepository, never()).saveAndFlush(any(Budget.class));
	}

	// Проверка версий бюджета

	@ParameterizedTest
	@ValueSource(strings = {"50000.00", "75000.00"})
	void shouldRejectUpdateWithIncorrectVersion(String amount) {
		mockExistingUser(USER_ID);

		Budget budget = createTestBudget();

		when(budgetRepository.findForUpdate(BUDGET_ID, USER_ID)).thenReturn(Optional.of(budget));

		UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal(amount), budget.getVersion() + 1);

		assertThrows(ConflictException.class, () -> budgetService.updateBudget(USER_ID, BUDGET_ID, request));

		assertEquals(INITIAL_AMOUNT, budget.getTotalAmount());

		verify(budgetRepository, never()).saveAndFlush(any(Budget.class));
	}

	@Test
	void shouldRejectConcurrentBudgetUpdate() {
		mockExistingUser(USER_ID);

		Budget budget = createTestBudget();

		when(budgetRepository.findForUpdate(BUDGET_ID, USER_ID)).thenReturn(Optional.of(budget));

		when(budgetRepository.saveAndFlush(budget))
				.thenThrow(new OptimisticLockingFailureException("Бюджет был изменен"));

		UpdateBudgetRequest request = new UpdateBudgetRequest(UPDATED_AMOUNT, budget.getVersion());

		assertThrows(ConflictException.class, () -> budgetService.updateBudget(USER_ID, BUDGET_ID, request));
	}

	// Проверка пользователя

	@Test
	void shouldRejectUnauthenticatedUser() {
		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, INITIAL_AMOUNT);

		assertThrows(UnauthorizedException.class, () -> budgetService.createBudget(null, request));

		verifyNoInteractions(budgetRepository, userRepository);
	}

	@Test
	void shouldRejectNonexistentUser() {
		when(userRepository.existsById(USER_ID)).thenReturn(false);

		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, INITIAL_AMOUNT);

		assertThrows(UnauthorizedException.class, () -> budgetService.createBudget(USER_ID, request));

		verifyNoInteractions(budgetRepository);
	}

	// Дополнительные проверки входных данных

	@Test
	void shouldRejectInvalidBudgetId() {
		mockExistingUser(USER_ID);

		ResponseStatusException exception =
				assertThrows(ResponseStatusException.class, () -> budgetService.getBudgetById(USER_ID, 0));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verifyNoInteractions(budgetRepository);
	}

	@Test
	void shouldRejectNullBudgetMonth() {
		mockExistingUser(USER_ID);

		ResponseStatusException exception =
				assertThrows(ResponseStatusException.class, () -> budgetService.existsBudget(USER_ID, null));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verifyNoInteractions(budgetRepository);
	}

	@Test
	void shouldRejectMonthOutsideSupportedYearRange() {
		mockExistingUser(USER_ID);

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class, () -> budgetService.existsBudget(USER_ID, YearMonth.of(10000, 1)));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verifyNoInteractions(budgetRepository);
	}

	/** Имитирует существование пользователя в базе данных. */
	private void mockExistingUser(Integer userId) {
		when(userRepository.existsById(userId)).thenReturn(true);
	}

	/** Создает тестовую сущность бюджета. */
	private Budget createTestBudget() {
		Budget budget = new Budget(USER_ID, MONTH, INITIAL_AMOUNT);
		ReflectionTestUtils.setField(budget, "id", BUDGET_ID);
		return budget;
	}
}
