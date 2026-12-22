package com.rebalance.service.budget;

import com.rebalance.domain.budget.BudgetContext;
import com.rebalance.entity.category.Category;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Пересчитывает измененный бюджет и публикует единый снимок до фиксации транзакции. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class BudgetChangeService {

	private final BudgetExpenseService expenses;
	private final ApplicationEventPublisher events;

	public BudgetChangeService(BudgetExpenseService expenses, ApplicationEventPublisher events) {
		this.expenses = expenses;
		this.events = events;
	}

	public BudgetExpenseService.BudgetSummary afterChange(BudgetContext budget) {
		return publish(budget, expenses.summarize(budget));
	}

	public BudgetExpenseService.BudgetSummary afterChange(BudgetContext budget, List<Category> categories) {
		return publish(budget, expenses.summarize(budget, categories));
	}

	private BudgetExpenseService.BudgetSummary publish(
			BudgetContext budget, BudgetExpenseService.BudgetSummary summary) {
		events.publishEvent(new BudgetExpensesChanged(budget.userId(), budget.budgetId(), summary.categories()));
		return summary;
	}
}
