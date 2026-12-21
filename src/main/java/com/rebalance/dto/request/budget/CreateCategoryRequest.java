package com.rebalance.dto.request.budget;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Map;

/** Данные для создания категории расходов */
public record CreateCategoryRequest(
		@NotBlank(message = "Название категории обязательно")
		@Size(max = 100, message = "Название не должно превышать 100 символов")
		String name,

		@NotNull(message = "Тип лимита обязателен")
		@Min(value = 1, message = "Недопустимый тип лимита")
		@Max(value = 2, message = "Недопустимый тип лимита")
		Integer limitTypeId,

		@NotNull(message = "Значение лимита обязательно")
		@DecimalMin(value = "0.00", message = "Лимит не может быть отрицательным")
		@Digits(integer = 10, fraction = 2)
		BigDecimal limitValue,

		Map<@NotNull @Positive Integer, @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal>
				limits) {

	/** Создает обычный запрос без перераспределения */
	public CreateCategoryRequest(String name, Integer limitTypeId, BigDecimal limitValue) {

		this(name, limitTypeId, limitValue, null);
	}

	/** Проверяет максимальное значение процентного лимита */
	@AssertTrue(message = "Процентный лимит не может превышать 100%")
	public boolean isLimitValueValid() {
		return limitTypeId == null
				|| limitValue == null
				|| limitTypeId != 1
				|| limitValue.compareTo(new BigDecimal("100")) <= 0;
	}

	/** Перераспределение при создании допускается только для процентов */
	@AssertTrue(message = "Перераспределение допускается только для процентных лимитов")
	public boolean isRedistributionValid() {
		return limits == null || (limitTypeId != null && limitTypeId == 1);
	}

	/** Проверяет отсутствие нулевого символа в названии категории */
	@AssertTrue(message = "Название категории содержит недопустимый символ")
	public boolean isNameValid() {
		return name == null || !name.contains("\u0000");
	}
}
