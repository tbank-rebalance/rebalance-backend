package com.rebalance.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class LimitThresholdsTest {

	@Test
	void comparesAmountsWithoutRoundingPercent() {
		BigDecimal limit = new BigDecimal("1000.00");
		assertThat(LimitThresholds.reached(new BigDecimal("799.99"), limit)).isEmpty();
		assertThat(LimitThresholds.reached(new BigDecimal("800.00"), limit)).containsExactly(80);
		assertThat(LimitThresholds.reached(new BigDecimal("999.99"), limit)).containsExactly(80);
		assertThat(LimitThresholds.reached(new BigDecimal("1000.00"), limit)).containsExactly(80, 100);
		assertThat(LimitThresholds.reached(new BigDecimal("1500.00"), limit)).containsExactly(80, 100);
	}

	@Test
	void handlesZeroLimitAndNegativeNetExpense() {
		assertThat(LimitThresholds.reached(BigDecimal.ZERO, BigDecimal.ZERO)).isEmpty();
		assertThat(LimitThresholds.reached(new BigDecimal("-0.01"), BigDecimal.ZERO))
				.isEmpty();
		assertThat(LimitThresholds.reached(new BigDecimal("0.01"), BigDecimal.ZERO))
				.containsExactly(80, 100);
		assertThatThrownBy(() -> LimitThresholds.reached(BigDecimal.ONE, BigDecimal.ONE.negate()))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
