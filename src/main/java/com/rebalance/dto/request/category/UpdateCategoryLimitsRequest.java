package com.rebalance.dto.request.category;

import com.rebalance.entity.category.LimitType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.Map;

/*Запрос на перераспределение лимитов бюджета*/
public record UpdateCategoryLimitsRequest(
		@NotNull(message = "Тип лимита обязателен") LimitType limitType,

		@NotEmpty(message = "Необходимо указать лимиты категорий")
		Map<@NotNull @Positive Integer, @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal>
				limits) {}
