package com.rebalance.service.goal;

import static org.assertj.core.api.Assertions.assertThat;

import com.rebalance.domain.goal.Goal;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class GoalMapperTests {

	@Test
	void calculatesProgressAndMonthlyContribution() {
		var goal = new Goal(1, "Цель", new BigDecimal("100.00"), new BigDecimal("25.00"), LocalDate.of(2026, 3, 1));
		var response = GoalMapper.toResponse(goal, LocalDate.of(2026, 1, 1));

		assertThat(response.status()).isEqualTo("ACTIVE");
		assertThat(response.remainingAmount()).isEqualByComparingTo("75.00");
		assertThat(response.progressPercent()).isEqualByComparingTo("25.00");
		assertThat(response.recommendedMonthlyContribution()).isEqualByComparingTo("37.50");
	}
}
