package com.rebalance.service.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rebalance.dto.response.budget.BudgetResponse;
import com.rebalance.dto.response.budget.CategoryAnalyticsResponse;
import com.rebalance.dto.response.budget.CategoryResponse;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

class BudgetAnalyticsServiceTest {
	@Test
	void ranksOnlyPositiveExpensesWithStableOrderAndFiveItemLimit() {
		BudgetService budgets = mock(BudgetService.class);
		var categories = List.of(
				category(8, -20),
				category(7, 0),
				category(6, 10),
				category(5, 10),
				category(4, 20),
				category(3, 30),
				category(2, 40),
				category(1, 10));
		when(budgets.getBudgetById(1, 2))
				.thenReturn(new BudgetResponse(
						2L,
						YearMonth.of(2026, 12),
						BigDecimal.valueOf(1000),
						BigDecimal.valueOf(120),
						BigDecimal.valueOf(880),
						categories,
						0,
						null,
						null));

		var result = new BudgetAnalyticsService(budgets).getAnalytics(1, 2);

		assertThat(result.categories())
				.extracting(CategoryAnalyticsResponse::categoryId)
				.containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L);
		assertThat(result.topCategories())
				.extracting(CategoryAnalyticsResponse::categoryId)
				.containsExactly(2L, 3L, 4L, 1L, 5L);
		assertThat(result.allocatedAmount()).isEqualByComparingTo("800");
		assertThat(result.uncategorizedSpentAmount()).isEqualByComparingTo("20");
		assertThat(result.usagePercent()).isEqualByComparingTo("12.00");
	}

	private static CategoryResponse category(long id, int spent) {
		return new CategoryResponse(
				id,
				"Категория " + id,
				2,
				BigDecimal.valueOf(100),
				BigDecimal.valueOf(100),
				BigDecimal.valueOf(spent),
				BigDecimal.valueOf(100 - spent));
	}
}
