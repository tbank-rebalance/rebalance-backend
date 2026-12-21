package com.rebalance.dto.request.budget;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.Map;

/** Данные для перераспределения лимитов категорий бюджета */
public record UpdateCategoryLimitsRequest(
		@NotNull(message = "Тип лимита обязателен")
		@Min(value = 1, message = "Недопустимый тип лимита")
		@Max(value = 2, message = "Недопустимый тип лимита")
		Integer limitTypeId,

		@NotNull(message = "Лимиты категорий обязательны")
		Map<@NotNull @Positive Integer, @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal>
				limits) {}
