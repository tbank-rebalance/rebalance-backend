package com.rebalance.dto.response.budget;

import java.math.BigDecimal;
import java.util.List;

/** Информация о бюджете */
public record BudgetResponse(
		Long budgetId,
		String month,
		BigDecimal totalAmount,
		BigDecimal spentAmount,
		BigDecimal remainingAmount,
		List<CategoryResponse> categories) {}
