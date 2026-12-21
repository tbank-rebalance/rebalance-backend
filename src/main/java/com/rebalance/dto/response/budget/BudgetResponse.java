package com.rebalance.dto.response.budget;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.rebalance.entity.budget.Budget;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/** Информация о бюджете */
public record BudgetResponse(
		Long budgetId,

		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "uuuu-MM")
		@Schema(type = "string", example = "2026-12", description = "Месяц в формате YYYY-MM, год от 0001 до 9999")
		YearMonth month,

		BigDecimal totalAmount,
		BigDecimal spentAmount,
		BigDecimal remainingAmount,
		List<CategoryResponse> categories,

		@Schema(description = "Версия суммы бюджета для следующего изменения")
		long version,

		LocalDateTime createdAt,
		LocalDateTime updatedAt) {

	/** Сумма расходов включает операции бюджета без категории. */
	public static BudgetResponse from(Budget budget, BigDecimal spent, List<CategoryResponse> categories) {
		return new BudgetResponse(
				budget.getId().longValue(),
				budget.getMonth(),
				budget.getTotalAmount(),
				spent,
				budget.getTotalAmount().subtract(spent),
				List.copyOf(categories),
				budget.getVersion(),
				budget.getCreatedAt(),
				budget.getUpdatedAt());
	}
}
