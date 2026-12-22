package com.rebalance.dto.request.transaction;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Данные для создания и изменения правила классификации. */
public record ClassificationRuleRequest(
		@NotNull(message = "Категория обязательна") @Positive(message = "Некорректный идентификатор категории")
		Integer categoryId,

		@Size(max = 255, message = "Название торговой точки не должно превышать 255 символов")
		@Pattern(regexp = "[^\\x00]*", message = "Название торговой точки содержит недопустимый символ")
		String merchantPattern,

		@Pattern(regexp = "^[0-9]{4}$", message = "MCC-код должен состоять из четырех цифр")
		String mcc,

		@Size(max = 255, message = "Ключевое слово не должно превышать 255 символов")
		@Pattern(regexp = "[^\\x00]*", message = "Ключевое слово содержит недопустимый символ")
		String keywordPattern,

		@NotNull(message = "Приоритет обязателен") @PositiveOrZero(message = "Приоритет не может быть отрицательным")
		Integer priority,

		@NotNull(message = "Активность правила обязательна") Boolean active) {

	/** Удаляет лишние пробелы из условий классификации. */
	public ClassificationRuleRequest {
		merchantPattern = normalize(merchantPattern);
		mcc = normalize(mcc);
		keywordPattern = normalize(keywordPattern);
	}

	/** Проверяет наличие хотя бы одного условия классификации. */
	@AssertTrue(message = "Необходимо указать хотя бы одно условие классификации")
	@Schema(hidden = true)
	public boolean isConditionValid() {
		return merchantPattern != null || mcc != null || keywordPattern != null;
	}

	/** Преобразует пустую строку в null. */
	private static String normalize(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}

		return value.strip();
	}
}
