package com.rebalance.dto.request.category;

import com.rebalance.entity.category.LimitType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/*Запрос на создание категории расходов*/
public record CreateCategoryRequest(
		@NotBlank(message = "Название категории обязательно")
		@Size(max = 100, message = "Название не должно превышать 100 символов")
		String name,

		@NotNull(message = "Тип лимита обязателен") LimitType limitType,

		@NotNull(message = "Значение лимита обязательно")
		@DecimalMin(value = "0.00", message = "Лимит не может быть отрицательным")
		@Digits(integer = 10, fraction = 2)
		BigDecimal limitValue) {}
