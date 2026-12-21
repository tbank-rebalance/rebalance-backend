package com.rebalance.dto.request.transaction;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;

/** Необязательные фильтры списка операций. Обе даты включаются в настроенной зоне транзакций. */
public record TransactionFilter(
		@DateTimeFormat(iso = ISO.DATE) @Schema(description = "Начало периода включительно", example = "2026-11-01")
		LocalDate from,

		@DateTimeFormat(iso = ISO.DATE) @Schema(description = "Конец периода включительно", example = "2026-11-30")
		LocalDate to,

		@Positive Integer categoryId,
		TransactionType type) {

	/** Проверяет порядок границ, если заданы обе даты. */
	@AssertTrue(message = "Начало периода не может быть позже конца")
	@Schema(hidden = true)
	public boolean isPeriodValid() {
		return from == null || to == null || !from.isAfter(to);
	}
}
