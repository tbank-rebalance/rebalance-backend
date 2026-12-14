package com.rebalance.dto.response.category;

import com.rebalance.entity.category.Category;
import com.rebalance.entity.category.LimitType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/*Информация о категории расходов*/
public record CategoryResponse(
		Integer id,
		Integer budgetId,
		String name,
		LimitType limitType,
		BigDecimal limitValue,
		BigDecimal calculatedAmount,
		LocalDateTime createdAt,
		LocalDateTime updatedAt) {

	public static CategoryResponse from(Category category, BigDecimal budgetAmount) {

		LimitType type = category.getLimitTypeId() == LimitType.PERCENT.getId() ? LimitType.PERCENT : LimitType.AMOUNT;

		BigDecimal amount = category.getLimitValue();

		if (type == LimitType.PERCENT) {
			amount = budgetAmount.multiply(amount).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
		}

		return new CategoryResponse(
				category.getId(),
				category.getBudgetId(),
				category.getName(),
				type,
				category.getLimitValue(),
				amount,
				category.getCreatedAt(),
				category.getUpdatedAt());
	}
}
