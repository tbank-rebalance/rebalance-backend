package com.rebalance.service.budget;

import com.rebalance.common.exception.ConflictException;
import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.response.budget.BudgetResponse;
import com.rebalance.entity.budget.Budget;
import com.rebalance.repository.budget.BudgetRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.YearMonth;
import java.util.Set;
import java.util.stream.Collectors;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/*Сервис управления месячными бюджетами пользователей
Идентификатор пользователя должен передаваться из проверенного контекста аутентификации*/
@Service
@Transactional(readOnly = true)
public class BudgetService {
	private static final String BUDGET_UNIQUE_CONSTRAINT = "uq_budget_user_month";

	private static final String BUDGET_NOT_FOUND = "Бюджет не найден";

	private static final String BUDGET_ALREADY_EXISTS = "Бюджет на выбранный месяц уже существует";

	private static final String BUDGET_VERSION_CONFLICT = "Бюджет уже был изменен. Получите актуальные данные";

	private final BudgetRepository budgetRepository;
	private final Validator validator;
	private final JdbcTemplate jdbcTemplate;

	/*Создает сервис управления бюджетами*/
	public BudgetService(BudgetRepository budgetRepository, Validator validator, JdbcTemplate jdbcTemplate) {
		this.budgetRepository = budgetRepository;
		this.validator = validator;
		this.jdbcTemplate = jdbcTemplate;
	}

	/*Создает месячный бюджет пользователя*/
	@Transactional
	public BudgetResponse createBudget(Integer userId, CreateBudgetRequest request) {
		validateUser(userId);
		validateRequest(request);
		validateMonth(request.month());

		if (budgetRepository.existsByUserIdAndMonth(userId, request.month().atDay(1))) {
			throw new ConflictException(BUDGET_ALREADY_EXISTS);
		}

		Budget budget =
				new Budget(userId, request.month(), request.totalAmount().setScale(2));
		try {
			Budget savedBudget = budgetRepository.saveAndFlush(budget);
			return BudgetResponse.from(savedBudget);
		} catch (DataIntegrityViolationException ex) {
			if (isDuplicateBudgetViolation(ex)) {
				throw new ConflictException(BUDGET_ALREADY_EXISTS);
			}
			throw ex;
		}
	}

	/*Проверяет существование бюджета на выбранный месяц*/
	public boolean existsBudget(Integer userId, YearMonth month) {
		validateUser(userId);
		validateMonth(month);

		return budgetRepository.existsByUserIdAndMonth(userId, month.atDay(1));
	}

	/*Возвращает бюджет пользователя по идентификатору*/
	public BudgetResponse getBudgetById(Integer userId, Integer budgetId) {
		validateUser(userId);
		validateBudgetId(budgetId);
		return BudgetResponse.from(findOwnedBudget(userId, budgetId));
	}

	/*Возвращает бюджет пользователя на выбранный месяц*/
	public BudgetResponse getBudgetByMonth(Integer userId, YearMonth month) {
		validateUser(userId);
		validateMonth(month);
		Budget budget = budgetRepository
				.findByUserIdAndMonth(userId, month.atDay(1))
				.orElseThrow(() -> new ResourceNotFoundException(BUDGET_NOT_FOUND));
		return BudgetResponse.from(budget);
	}

	/*Изменяет общую сумму бюджета пользователя*/
	@Transactional
	public BudgetResponse updateBudget(Integer userId, Integer budgetId, UpdateBudgetRequest request) {
		validateUser(userId);
		validateBudgetId(budgetId);
		Budget budget = findOwnedBudget(userId, budgetId);
		validateRequest(request);

		if (budget.getVersion() != request.expectedVersion()) {
			throw new ConflictException(BUDGET_VERSION_CONFLICT);
		}

		if (budget.getTotalAmount().compareTo(request.totalAmount()) == 0) {
			return BudgetResponse.from(budget);
		}

		budget.updateTotalAmount(request.totalAmount().setScale(2));
		try {
			Budget updatedBudget = budgetRepository.saveAndFlush(budget);
			return BudgetResponse.from(updatedBudget);
		} catch (OptimisticLockingFailureException ex) {
			throw new ConflictException(BUDGET_VERSION_CONFLICT);
		}
	}

	/*Находит бюджет с учетом его принадлежности пользователю*/
	private Budget findOwnedBudget(Integer userId, Integer budgetId) {
		return budgetRepository
				.findByIdAndUserId(budgetId, userId)
				.orElseThrow(() -> new ResourceNotFoundException(BUDGET_NOT_FOUND));
	}

	/*Проверяет существование пользователя*/
	private void validateUser(Integer userId) {
		if (userId == null || userId <= 0) {
			throw new UnauthorizedException();
		}

		Boolean exists = jdbcTemplate.queryForObject("""
				SELECT EXISTS (
					SELECT 1
					FROM "user"
					WHERE user_id = ?
				)
				""", Boolean.class, userId);

		if (!exists) {
			throw new UnauthorizedException();
		}
	}

	/*Проверяет корректность идентификатора бюджета. */
	private void validateBudgetId(Integer budgetId) {
		if (budgetId == null || budgetId <= 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный идентификатор бюджета");
		}
	}

	/*Проверяет обязательность и допустимый диапазон месяца*/
	private void validateMonth(YearMonth month) {
		if (month == null || month.getYear() < 1 || month.getYear() > 9999) {
			throw new ResponseStatusException(
					HttpStatus.BAD_REQUEST, "Месяц бюджета должен соответствовать формату YYYY-MM");
		}
	}

	/*Проверяет входные данные средствами Jakarta Bean Validation*/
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

	/*Определяет нарушение ограничения уникальности бюджета*/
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
