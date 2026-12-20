package com.rebalance.dto.response.budget;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** Информация о бюджете */
public record BudgetResponse(
		Long budgetId,

		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "uuuu-MM")
		YearMonth month,

		BigDecimal totalAmount,
		BigDecimal spentAmount,
		BigDecimal remainingAmount,
		List<CategoryResponse> categories) {}
