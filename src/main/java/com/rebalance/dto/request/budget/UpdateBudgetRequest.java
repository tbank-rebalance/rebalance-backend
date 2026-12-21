package com.rebalance.dto.request.budget;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/** Данные для изменения общей суммы бюджета */
public record UpdateBudgetRequest(
		@NotNull(message = "Общая сумма бюджета обязательна")
		@DecimalMin(value = "0.00", message = "Общая сумма бюджета не может быть отрицательной")
		@Digits(
				integer = 10,
				fraction = 2,
				message = "Общая сумма должна содержать не более 10 цифр до запятой и 2 после")
		BigDecimal totalAmount,

		@NotNull(message = "Версия бюджета обязательна")
		@PositiveOrZero(message = "Версия бюджета не может быть отрицательной")
		@Schema(description = "Значение version из последнего ответа сервера", example = "0")
		Long expectedVersion) {}
