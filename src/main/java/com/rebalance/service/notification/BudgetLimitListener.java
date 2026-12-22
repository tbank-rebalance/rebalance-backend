package com.rebalance.service.notification;

import com.rebalance.dto.response.budget.CategoryResponse;
import com.rebalance.service.budget.BudgetExpensesChanged;
import java.util.Comparator;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Проверяет пороги из снимка изменения, не выполняя собственных расчетов расходов. */
@Component
public class BudgetLimitListener {

	private final NotificationService notifications;

	public BudgetLimitListener(NotificationService notifications) {
		this.notifications = notifications;
	}

	/** Синхронно сохраняет уведомления в той же транзакции, пока удерживается блокировка бюджета. */
	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void onBudgetChanged(BudgetExpensesChanged event) {
		for (CategoryResponse category : event.categories().stream()
				.sorted(Comparator.comparing(CategoryResponse::categoryId))
				.toList()) {
			notifications.checkCategoryLimit(
					event.userId(),
					event.budgetId(),
					category.categoryId().intValue(),
					category.spentAmount(),
					category.limitAmount());
		}
	}
}
