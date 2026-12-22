package com.rebalance.service.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.rebalance.domain.budget.BudgetContext;
import com.rebalance.dto.response.budget.CategoryResponse;
import com.rebalance.entity.category.Category;
import com.rebalance.entity.category.LimitType;
import com.rebalance.repository.category.CategoryRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class BudgetChangeServiceTest {

	/** Изменение бюджета передает один снимок расходов подписчику уведомлений. */
	@Test
	void publishesCalculatedExpensesWithoutReadingBudgetAgain() {
		var repository = mock(CategoryRepository.class);
		var publisher = mock(ApplicationEventPublisher.class);
		var expenses = new BudgetExpenseService(repository, ZoneId.of("+04:00"));
		var changes = new BudgetChangeService(expenses, publisher);
		var budget = new BudgetContext(1, 2, YearMonth.of(2026, 12), new BigDecimal("1000.00"));
		var from = LocalDateTime.parse("2026-11-30T20:00:00");
		var to = LocalDateTime.parse("2026-12-31T20:00:00");
		var category = mock(Category.class);
		when(category.getId()).thenReturn(3);
		when(category.getName()).thenReturn("Продукты");
		when(category.getLimitTypeId()).thenReturn(LimitType.AMOUNT.getId());
		when(category.getLimitValue()).thenReturn(new BigDecimal("100.00"));
		when(repository.findAllByBudgetId(2)).thenReturn(List.of(category));
		var spent = mock(CategoryRepository.CategorySpent.class);
		when(spent.getCategoryId()).thenReturn(3);
		when(spent.getSpentAmount()).thenReturn(new BigDecimal("80.00"));
		when(repository.findSpentByBudget(1, 2, from, to)).thenReturn(List.of(spent));

		var summary = changes.afterChange(budget);

		assertThat(summary.spentAmount()).isEqualByComparingTo("80.00");
		var expected = new CategoryResponse(
				3L,
				"Продукты",
				LimitType.AMOUNT.getId(),
				new BigDecimal("100.00"),
				new BigDecimal("100.00"),
				new BigDecimal("80.00"),
				new BigDecimal("20.00"));
		assertThat(summary.categories()).containsExactly(expected);
		verify(repository).findAllByBudgetId(2);
		verify(repository).findSpentByBudget(1, 2, from, to);
		verifyNoMoreInteractions(repository);
		verify(publisher).publishEvent(new BudgetExpensesChanged(1, 2, List.of(expected)));
	}
}
