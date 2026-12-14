package com.rebalance.dto.request.budget;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/*Запрос на изменение общей суммы месячного бюджета*/
public record UpdateBudgetRequest(
		@NotNull(message = "Общая сумма бюджета обязательна")
		@DecimalMin(value = "0.01", message = "Сумма бюджета должна быть не менее 0.01")
		@Digits(
				integer = 10,
				fraction = 2,
				message = "Сумма бюджета должна содержать не более 10 целых " + "и 2 дробных цифр")
		BigDecimal totalAmount) {}
