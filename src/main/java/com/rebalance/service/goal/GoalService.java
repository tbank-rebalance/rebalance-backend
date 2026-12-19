package com.rebalance.service.goal;

import com.rebalance.common.exception.ConflictException;
import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.domain.goal.Goal;
import com.rebalance.dto.request.goal.SaveGoalRequest;
import com.rebalance.dto.response.goal.GoalResponse;
import com.rebalance.repository.goal.GoalRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Управляет параметрами целей накоплений пользователя. */
@Service
public class GoalService {

	private static final BigDecimal MAX_BALANCE = new BigDecimal("9999999999.99");
	private static final BigDecimal ZERO_AMOUNT = new BigDecimal("0.00");

	private final GoalRepository goals;
	private final Clock clock;

	/** Создаёт сервис целей с часами приложения. */
	public GoalService(GoalRepository goals, Clock clock) {
		this.goals = goals;
		this.clock = clock;
	}

	/** Проверяет срок и создаёт цель. */
	public GoalResponse create(int userId, SaveGoalRequest request) {
		LocalDate today = LocalDate.now(clock);
		validateDeadline(request.deadline(), today);
		String status = request.deadline().isAfter(today) ? "ACTIVE" : "EXPIRED";
		return toResponse(goals.create(userId, request, status), today);
	}

	/** Возвращает все цели пользователя. */
	public List<GoalResponse> list(int userId) {
		LocalDate today = LocalDate.now(clock);
		return goals.findAll(userId).stream()
				.map(goal -> toResponse(goal, today))
				.toList();
	}

	/** Возвращает цель владельца или сообщает, что она не найдена. */
	public GoalResponse get(int userId, int goalId) {
		return toResponse(goals.find(userId, goalId).orElseThrow(GoalService::notFound), LocalDate.now(clock));
	}

	/** Проверяет срок и обновляет цель владельца. */
	public GoalResponse update(int userId, int goalId, SaveGoalRequest request) {
		LocalDateTime now = LocalDateTime.now(clock);
		validateDeadline(request.deadline(), now.toLocalDate());
		Goal goal = goals.update(userId, goalId, request, now).orElseThrow(GoalService::notFound);
		return toResponse(goal, now.toLocalDate());
	}

	/** Зачисляет пополнение и сохраняет ключ повтора в одной транзакции. */
	@Transactional
	public GoalResponse contribute(int userId, int goalId, String key, BigDecimal amount) {
		Goal goal = goals.lock(userId, goalId).orElseThrow(GoalService::notFound);
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		if (!goals.insertContribution(goalId, key, amount)) {
			if (!goals.matchesContribution(goalId, key, amount)) {
				throw new ConflictException("Ключ пополнения уже использован для другого запроса");
			}
			return toResponse(goal, today);
		}

		BigDecimal balance = goal.currentAmount().add(amount);
		if (balance.compareTo(MAX_BALANCE) > 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Превышена допустимая сумма накоплений");
		}
		String status = status(balance, goal.targetAmount(), goal.deadline(), today);
		return toResponse(goals.updateBalance(userId, goalId, balance, status, now), today);
	}

	/** Удаляет цель владельца. */
	public void delete(int userId, int goalId) {
		if (!goals.delete(userId, goalId)) {
			throw notFound();
		}
	}

	/** Проверяет, что срок не раньше сегодняшней даты. */
	private static void validateDeadline(LocalDate deadline, LocalDate today) {
		if (deadline.isBefore(today)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Срок цели не может быть в прошлом");
		}
	}

	/** Рассчитывает показатели на дату ответа, в том числе после истечения срока. */
	private static GoalResponse toResponse(Goal goal, LocalDate today) {
		BigDecimal target = goal.targetAmount();
		BigDecimal balance = goal.currentAmount();
		BigDecimal remaining = target.subtract(balance).max(ZERO_AMOUNT);
		BigDecimal progress = balance.min(target).movePointRight(2).divide(target, 2, RoundingMode.DOWN);
		BigDecimal monthly = null;
		if (remaining.signum() == 0) {
			monthly = ZERO_AMOUNT;
		} else if (goal.deadline().isAfter(today)) {
			long months = ChronoUnit.MONTHS.between(today, goal.deadline());
			if (today.plusMonths(months).isBefore(goal.deadline())) {
				months++;
			}
			monthly = remaining.divide(BigDecimal.valueOf(months), 2, RoundingMode.CEILING);
		}
		return new GoalResponse(
				goal.goalId(),
				goal.title(),
				target,
				balance,
				goal.deadline(),
				status(balance, target, goal.deadline(), today),
				progress,
				remaining,
				monthly);
	}

	private static String status(BigDecimal balance, BigDecimal target, LocalDate deadline, LocalDate today) {
		if (balance.compareTo(target) >= 0) {
			return "COMPLETED";
		}
		return deadline.isAfter(today) ? "ACTIVE" : "EXPIRED";
	}

	/** Возвращает одинаковую ошибку для отсутствующей и чужой цели. */
	private static ResourceNotFoundException notFound() {
		return new ResourceNotFoundException("Цель накоплений не найдена");
	}
}
