package com.rebalance.dto.response.budget;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** Плановые и фактические расходы категории. */
public record CategoryAnalyticsResponse(
		Long categoryId,
		String name,
		Integer limitTypeId,
		BigDecimal limitValue,
		BigDecimal limitAmount,
		BigDecimal spentAmount,
		BigDecimal remainingAmount,

		@Schema(description = "Процент использования лимита; null при нулевом лимите")
		BigDecimal usagePercent) {}
