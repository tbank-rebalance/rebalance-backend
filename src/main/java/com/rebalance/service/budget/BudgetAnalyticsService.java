package com.rebalance.service.budget;

import com.rebalance.dto.response.budget.BudgetAnalyticsResponse;
import com.rebalance.dto.response.budget.CategoryAnalyticsResponse;
import com.rebalance.dto.response.budget.CategoryResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import org.springframework.stereotype.Service;

/** Формирует аналитику из единого снимка расходов и лимитов бюджета. */
@Service
public class BudgetAnalyticsService {
	private static final int TOP_SIZE = 5;

	private final BudgetService budgetService;

	public BudgetAnalyticsService(BudgetService budgetService) {
		this.budgetService = budgetService;
	}

	/** Пересчитывает аналитику при каждом запросе, используя проверку владельца в BudgetService. */
	public BudgetAnalyticsResponse getAnalytics(Integer userId, Integer budgetId) {
		var budget = budgetService.getBudgetById(userId, budgetId);
		var categories = budget.categories().stream()
				.map(BudgetAnalyticsService::toAnalytics)
				.sorted(Comparator.comparing(CategoryAnalyticsResponse::categoryId))
				.toList();

		BigDecimal allocated = categories.stream()
				.map(CategoryAnalyticsResponse::limitAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal categorizedSpent = categories.stream()
				.map(CategoryAnalyticsResponse::spentAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add);

		var top = categories.stream()
				.filter(category -> category.spentAmount().signum() > 0)
				.sorted(Comparator.comparing(CategoryAnalyticsResponse::spentAmount)
						.reversed()
						.thenComparing(CategoryAnalyticsResponse::categoryId))
				.limit(TOP_SIZE)
				.toList();

		return new BudgetAnalyticsResponse(
				budget.budgetId(),
				budget.month(),
				budget.totalAmount(),
				budget.spentAmount(),
				budget.remainingAmount(),
				usagePercent(budget.spentAmount(), budget.totalAmount()),
				allocated,
				budget.spentAmount().subtract(categorizedSpent),
				categories,
				top);
	}

	private static CategoryAnalyticsResponse toAnalytics(CategoryResponse category) {
		return new CategoryAnalyticsResponse(
				category.categoryId(),
				category.name(),
				category.limitTypeId(),
				category.limitValue(),
				category.limitAmount(),
				category.spentAmount(),
				category.remainingAmount(),
				usagePercent(category.spentAmount(), category.limitAmount()));
	}

	/** Нулевой лимит не имеет определенного процента использования. */
	private static BigDecimal usagePercent(BigDecimal spent, BigDecimal limit) {
		return limit.signum() == 0 ? null : spent.movePointRight(2).divide(limit, 2, RoundingMode.HALF_UP);
	}
}
