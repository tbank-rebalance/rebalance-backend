package com.rebalance.dto.response.budget;

import com.rebalance.entity.budget.Budget;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;

/*Информация о месячном бюджете пользователя*/
public record BudgetResponse(
		Integer id,
		YearMonth month,
		BigDecimal totalAmount,
		LocalDateTime createdAt,
		LocalDateTime updatedAt,
		long version) {

	/*Преобразует сущность бюджета в DTO ответа*/
	public static BudgetResponse from(Budget budget) {
		return new BudgetResponse(
				budget.getId(),
				budget.getMonth(),
				budget.getTotalAmount(),
				budget.getCreatedAt(),
				budget.getUpdatedAt(),
				budget.getVersion());
	}
}
