package com.rebalance.dto.response.budget;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** Актуальная аналитика месячного бюджета. */
public record BudgetAnalyticsResponse(
		Long budgetId,

		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "uuuu-MM") @Schema(type = "string", example = "2026-12")
		YearMonth month,

		BigDecimal totalAmount,
		BigDecimal spentAmount,
		BigDecimal remainingAmount,

		@Schema(description = "Процент использования бюджета; null при нулевом бюджете")
		BigDecimal usagePercent,

		@Schema(description = "Сумма денежных лимитов всех категорий")
		BigDecimal allocatedAmount,

		@Schema(description = "Чистые расходы, не отнесенные к категориям бюджета")
		BigDecimal uncategorizedSpentAmount,

		List<CategoryAnalyticsResponse> categories,

		@Schema(description = "До пяти категорий с положительными чистыми расходами по убыванию")
		List<CategoryAnalyticsResponse> topCategories) {}
