package com.rebalance.dto.request.budget;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.YearMonth;

/** Данные для создания бюджета */
public record CreateBudgetRequest(
		@NotNull(message = "Месяц обязателен")
		@Schema(type = "string", example = "2026-12", description = "Месяц в формате YYYY-MM, год от 0001 до 9999")
		YearMonth month,

		@NotNull(message = "Общая сумма бюджета обязательна")
		@DecimalMin(value = "0.00", message = "Общая сумма бюджета не может быть отрицательной")
		@Digits(
				integer = 10,
				fraction = 2,
				message = "Общая сумма должна содержать не более 10 цифр до запятой и 2 после")
		BigDecimal totalAmount) {

	@JsonIgnore
	@AssertTrue(message = "Год должен быть от 0001 до 9999")
	public boolean isMonthValid() {
		return month == null || (month.getYear() >= 1 && month.getYear() <= 9999);
	}
}
