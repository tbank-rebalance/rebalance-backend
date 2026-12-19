package com.rebalance.dto.response.goal;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Сохранённые параметры и текущее состояние цели накоплений. */
public record GoalResponse(
		int goalId,
		String title,
		BigDecimal targetAmount,
		BigDecimal currentAmount,
		LocalDate deadline,
		String status,
		BigDecimal progressPercent,
		BigDecimal remainingAmount,
		BigDecimal recommendedMonthlyContribution) {}
