package com.rebalance.service.budget;

import com.rebalance.dto.response.budget.CategoryResponse;
import java.util.List;

/** Снимок расходов и лимитов после изменения бюджета в текущей транзакции. */
public record BudgetExpensesChanged(int userId, int budgetId, List<CategoryResponse> categories) {

	public BudgetExpensesChanged {
		categories = List.copyOf(categories);
	}
}
