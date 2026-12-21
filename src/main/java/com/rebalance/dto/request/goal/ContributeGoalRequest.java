package com.rebalance.dto.request.goal;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/** Сумма пополнения цели накоплений. */
public record ContributeGoalRequest(
		@NotNull @Positive @Digits(integer = 10, fraction = 2)
		BigDecimal amount) {}
