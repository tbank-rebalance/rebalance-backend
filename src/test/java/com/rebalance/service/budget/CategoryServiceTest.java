package com.rebalance.service.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.rebalance.domain.budget.BudgetContext;
import com.rebalance.entity.category.Category;
import com.rebalance.entity.category.LimitType;
import com.rebalance.repository.category.CategoryRepository;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Модульные тесты сервиса категорий. */
class CategoryServiceTest {

	private final CategoryRepository categoryRepository = mock(CategoryRepository.class);

	private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

	private final Validator validator = mock(Validator.class);

	private final BudgetChangeService changes = mock(BudgetChangeService.class);

	private final CategoryService categoryService = new CategoryService(
			categoryRepository,
			validator,
			new BudgetAccessService(jdbcTemplate),
			new BudgetExpenseService(categoryRepository, ZoneId.of("+04:00")),
			changes);

	/** Проверяет получение расходов всех категорий одним запросом. */
	@Test
	void loadsCategoryExpensesInSingleQuery() {
		int userId = 1;
		int budgetId = 2;

		Category first = category(10, budgetId, "Продукты");
		Category second = category(20, budgetId, "Транспорт");

		when(jdbcTemplate.query(
						contains("FOR SHARE"),
						org.mockito.ArgumentMatchers.<RowMapper<BudgetContext>>any(),
						eq(budgetId),
						eq(userId)))
				.thenReturn(List.of(
						new BudgetContext(userId, budgetId, YearMonth.of(2026, 12), new BigDecimal("1000.00"))));

		when(categoryRepository.findAllByBudgetId(budgetId)).thenReturn(List.of(first, second));

		CategoryRepository.CategorySpent spent = mock(CategoryRepository.CategorySpent.class);

		when(spent.getCategoryId()).thenReturn(10);

		when(spent.getSpentAmount()).thenReturn(new BigDecimal("50.00"));

		LocalDateTime fromUtc = LocalDateTime.parse("2026-11-30T20:00:00");
		LocalDateTime toUtc = LocalDateTime.parse("2026-12-31T20:00:00");
		when(categoryRepository.findSpentByBudget(userId, budgetId, fromUtc, toUtc))
				.thenReturn(List.of(spent));

		var result = categoryService.getCategories(userId, budgetId);

		assertThat(result).hasSize(2);

		assertThat(result.get(0).spentAmount()).isEqualByComparingTo("50.00");

		assertThat(result.get(1).spentAmount()).isEqualByComparingTo("0.00");

		verify(categoryRepository, times(1)).findSpentByBudget(userId, budgetId, fromUtc, toUtc);
		verify(jdbcTemplate)
				.query(
						contains("FOR SHARE"),
						org.mockito.ArgumentMatchers.<RowMapper<BudgetContext>>any(),
						eq(budgetId),
						eq(userId));
		verifyNoMoreInteractions(jdbcTemplate);
		verifyNoInteractions(changes);
	}

	/** Создаёт категорию для модульного теста. */
	private Category category(int id, int budgetId, String name) {

		Category category = mock(Category.class);

		when(category.getId()).thenReturn(id);
		when(category.getBudgetId()).thenReturn(budgetId);
		when(category.getName()).thenReturn(name);

		when(category.getLimitTypeId()).thenReturn(LimitType.AMOUNT.getId());

		when(category.getLimitValue()).thenReturn(new BigDecimal("100.00"));

		return category;
	}
}
