package com.rebalance.dto.response.budget;

import java.math.BigDecimal;

/** Информация о категории расходов */
public record CategoryResponse(
		Long categoryId,
		String name,
		Integer limitTypeId,
		BigDecimal limitValue,
		BigDecimal limitAmount,
		BigDecimal spentAmount,
		BigDecimal remainingAmount) {}
