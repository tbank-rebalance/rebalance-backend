package com.rebalance.dto.request.budget;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.YearMonth;

/*Запрос на создание месячного бюджета пользователя*/
public record CreateBudgetRequest(
		@NotNull(message = "Месяц бюджета обязателен") YearMonth month,

		@NotNull(message = "Общая сумма бюджета обязательна")
		@PositiveOrZero(message = "Сумма бюджета не может быть отрицательной")
		@Digits(
				integer = 10,
				fraction = 2,
				message = "Сумма бюджета должна содержать не более 10 целых и 2 дробных цифр")
		BigDecimal totalAmount) {}
