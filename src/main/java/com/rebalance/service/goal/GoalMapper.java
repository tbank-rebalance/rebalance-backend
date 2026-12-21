package com.rebalance.service.goal;

import com.rebalance.domain.goal.Goal;
import com.rebalance.dto.response.goal.GoalResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Преобразует цель в ответ с показателями на указанную дату. */
final class GoalMapper {

	private static final BigDecimal ZERO_AMOUNT = new BigDecimal("0.00");

	private GoalMapper() {}

	static GoalResponse toResponse(Goal goal, LocalDate today) {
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
				GoalService.status(balance, target, goal.deadline(), today),
				progress,
				remaining,
				monthly);
	}
}
