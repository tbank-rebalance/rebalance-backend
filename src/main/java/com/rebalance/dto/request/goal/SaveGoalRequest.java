package com.rebalance.dto.request.goal;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Параметры создания или изменения цели накоплений. */
public record SaveGoalRequest(
		@NotBlank @Size(max = 150) @Pattern(regexp = "[^\\x00]*")
		String title,

		@NotNull @Positive @Digits(integer = 10, fraction = 2)
		BigDecimal targetAmount,

		@NotNull LocalDate deadline) {}
