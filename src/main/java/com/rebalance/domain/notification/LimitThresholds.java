package com.rebalance.domain.notification;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Проверяет фактические расходы без округления процента использования. */
public final class LimitThresholds {

	private LimitThresholds() {}

	public static List<Integer> reached(BigDecimal spentAmount, BigDecimal limitAmount) {
		Objects.requireNonNull(spentAmount, "spentAmount");
		Objects.requireNonNull(limitAmount, "limitAmount");
		if (limitAmount.signum() < 0) {
			throw new IllegalArgumentException("Лимит не может быть отрицательным");
		}
		if (spentAmount.signum() <= 0) {
			return List.of();
		}
		// Положительный расход при нулевом лимите превышает оба порога.
		BigDecimal spentTimesHundred = spentAmount.movePointRight(2);
		List<Integer> thresholds = new ArrayList<>();
		for (int threshold : List.of(80, 100)) {
			if (spentTimesHundred.compareTo(limitAmount.multiply(BigDecimal.valueOf(threshold))) >= 0) {
				thresholds.add(threshold);
			}
		}
		return List.copyOf(thresholds);
	}
}
