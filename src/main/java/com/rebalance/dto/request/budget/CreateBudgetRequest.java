package com.rebalance.dto.request.budget;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;

/** Данные для создания бюджета*/
public record CreateBudgetRequest(
		@NotNull(message = "Месяц обязателен")
		@Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Месяц должен быть в формате YYYY-MM")
		String month,

		@NotNull(message = "Общая сумма бюджета обязательна")
		@DecimalMin(value = "0.00", message = "Общая сумма бюджета не может быть отрицательной")
		@Digits(
				integer = 10,
				fraction = 2,
				message = "Общая сумма должна содержать не более 10 цифр до запятой и 2 после")
		BigDecimal totalAmount) {}
