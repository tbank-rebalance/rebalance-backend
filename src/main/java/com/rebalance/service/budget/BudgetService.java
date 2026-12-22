package com.rebalance.service.budget;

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
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.YearMonth;
import java.util.Set;
import java.util.stream.Collectors;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Управляет бюджетами. Идентификатор владельца поступает из проверенного контекста аутентификации. */
@Service
@Transactional
public class BudgetService {
	private static final String BUDGET_UNIQUE_CONSTRAINT = "uq_budget_user_month";

	private static final String BUDGET_NOT_FOUND = "Бюджет не найден";

	private static final String BUDGET_ALREADY_EXISTS = "Бюджет на выбранный месяц уже существует";

	private static final String BUDGET_VERSION_CONFLICT = "Бюджет уже был изменен. Получите актуальные данные";

	private final BudgetRepository budgetRepository;
	private final Validator validator;
	private final UserRepository userRepository;
	private final BudgetExpenseService expenses;
	private final BudgetChangeService changes;

	/** Создает сервис управления бюджетами. */
	public BudgetService(
			BudgetRepository budgetRepository,
			Validator validator,
			UserRepository userRepository,
			BudgetExpenseService expenses,
			BudgetChangeService changes) {
		this.budgetRepository = budgetRepository;
		this.validator = validator;
		this.userRepository = userRepository;
		this.expenses = expenses;
		this.changes = changes;
	}

	/** Создает месячный бюджет пользователя. */
	public BudgetResponse createBudget(Integer userId, CreateBudgetRequest request) {
		validateUser(userId);
		validateRequest(request);
		validateMonth(request.month());

		if (budgetRepository.existsByUserIdAndMonth(userId, request.month().atDay(1))) {
			throw new ConflictException(BUDGET_ALREADY_EXISTS);
		}

		Budget budget =
				new Budget(userId, request.month(), request.totalAmount().setScale(2));
		Budget savedBudget;
		try {
			savedBudget = budgetRepository.saveAndFlush(budget);
		} catch (DataIntegrityViolationException ex) {
			if (isDuplicateBudgetViolation(ex)) {
				throw new ConflictException(BUDGET_ALREADY_EXISTS);
			}
			throw ex;
		}
		return toResponse(savedBudget);
	}

	/** Проверяет существование бюджета на выбранный месяц. */
	@Transactional(readOnly = true)
	public boolean existsBudget(Integer userId, YearMonth month) {
		validateUser(userId);
		validateMonth(month);

		return budgetRepository.existsByUserIdAndMonth(userId, month.atDay(1));
	}

	/** Возвращает бюджет пользователя по идентификатору. */
	public BudgetResponse getBudgetById(Integer userId, Integer budgetId) {
		validateUser(userId);
		validateBudgetId(budgetId);
		return toResponse(findOwnedBudget(userId, budgetId));
	}

	/** Возвращает бюджет пользователя на выбранный месяц. */
	public BudgetResponse getBudgetByMonth(Integer userId, YearMonth month) {
		validateUser(userId);
		validateMonth(month);
		Budget budget = budgetRepository
				.findByUserIdAndMonth(userId, month.atDay(1))
				.orElseThrow(() -> new ResourceNotFoundException(BUDGET_NOT_FOUND));
		return toResponse(budget);
	}

	/** Изменяет общую сумму бюджета пользователя. */
	public BudgetResponse updateBudget(Integer userId, Integer budgetId, UpdateBudgetRequest request) {
		validateUser(userId);
		validateBudgetId(budgetId);
		Budget budget = budgetRepository
				.findForUpdate(budgetId, userId)
				.orElseThrow(() -> new ResourceNotFoundException(BUDGET_NOT_FOUND));
		validateRequest(request);

		if (budget.getVersion() != request.expectedVersion()) {
			throw new ConflictException(BUDGET_VERSION_CONFLICT);
		}

		expenses.validateBudgetAmount(budgetId, request.totalAmount());
		if (budget.getTotalAmount().compareTo(request.totalAmount()) == 0) {
			return toResponse(budget);
		}

		budget.updateTotalAmount(request.totalAmount().setScale(2));
		Budget updatedBudget;
		try {
			updatedBudget = budgetRepository.saveAndFlush(budget);
		} catch (OptimisticLockingFailureException ex) {
			throw new ConflictException(BUDGET_VERSION_CONFLICT);
		}
		var summary = changes.afterChange(context(updatedBudget));
		return BudgetResponse.from(updatedBudget, summary.spentAmount(), summary.categories());
	}

	/** Считает расходы и остаток, пока бюджет защищен транзакцией. */
	private BudgetResponse toResponse(Budget budget) {
		var summary = expenses.summarize(context(budget));
		return BudgetResponse.from(budget, summary.spentAmount(), summary.categories());
	}

	private static BudgetContext context(Budget budget) {
		return new BudgetContext(budget.getUserId(), budget.getId(), budget.getMonth(), budget.getTotalAmount());
	}

	/** Находит бюджет с учетом его принадлежности пользователю. */
	private Budget findOwnedBudget(Integer userId, Integer budgetId) {
		return budgetRepository
				.findByIdAndUserId(budgetId, userId)
				.orElseThrow(() -> new ResourceNotFoundException(BUDGET_NOT_FOUND));
	}

	/** Проверяет существование пользователя. */
	private void validateUser(Integer userId) {
		if (userId == null || userId <= 0 || !userRepository.existsById(userId)) {
			throw new UnauthorizedException();
		}
	}

	/** Проверяет корректность идентификатора бюджета. */
	private void validateBudgetId(Integer budgetId) {
		if (budgetId == null || budgetId <= 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный идентификатор бюджета");
		}
	}

	/** Проверяет обязательность и допустимый диапазон месяца. */
	private void validateMonth(YearMonth month) {
		if (month == null || month.getYear() < 1 || month.getYear() > 9999) {
			throw new ResponseStatusException(
					HttpStatus.BAD_REQUEST, "Месяц бюджета должен соответствовать формату YYYY-MM");
		}
	}

	/** Проверяет входные данные средствами Jakarta Bean Validation. */
	private <T> void validateRequest(T request) {
		if (request == null) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Данные запроса обязательны");
		}
		Set<ConstraintViolation<T>> violations = validator.validate(request);
		if (!violations.isEmpty()) {
			String message = violations.stream()
					.map(ConstraintViolation::getMessage)
					.sorted()
					.collect(Collectors.joining("; "));
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
		}
	}

	/** Определяет нарушение ограничения уникальности бюджета. */
	private boolean isDuplicateBudgetViolation(Throwable exception) {
		Throwable cause = exception;
		while (cause != null) {
			if (cause instanceof ConstraintViolationException violation
					&& BUDGET_UNIQUE_CONSTRAINT.equals(violation.getConstraintName())) {
				return true;
			}
			cause = cause.getCause();
		}
		return false;
	}
}
