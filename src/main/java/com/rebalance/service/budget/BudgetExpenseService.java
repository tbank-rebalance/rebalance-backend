package com.rebalance.service.budget;

import com.rebalance.domain.budget.BudgetContext;
import com.rebalance.domain.transaction.TransactionDates;
import com.rebalance.dto.response.budget.CategoryResponse;
import com.rebalance.entity.category.Category;
import com.rebalance.entity.category.LimitType;
import com.rebalance.repository.category.CategoryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Единый расчет расходов и денежных эквивалентов лимитов без повторного чтения бюджета. */
@Service
public class BudgetExpenseService {

	private static final BigDecimal ONE_KOPECK = new BigDecimal("0.01");
	private final CategoryRepository categoryRepository;
	private final ZoneId operationsZone;

	public BudgetExpenseService(
			CategoryRepository categoryRepository, @Value("${transactions.time-zone}") ZoneId operationsZone) {
		this.categoryRepository = categoryRepository;
		this.operationsZone = operationsZone;
	}

	/** Вызывается внутри транзакции с уже защищенной строкой бюджета. */
	public BudgetSummary summarize(BudgetContext budget) {
		return summarize(budget, categoryRepository.findAllByBudgetId(budget.budgetId()));
	}

	/**
	 * Проверяет допустимость новой суммы бюджета.
	 * Вызывающий сервис должен предварительно заблокировать строку бюджета.
	 */
	public void validateBudgetAmount(Integer budgetId, BigDecimal newAmount) {

		BigDecimal totalLimits = categoryRepository.sumLimits(budgetId, LimitType.AMOUNT.getId());

		if (totalLimits.compareTo(newAmount) > 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Сумма бюджета меньше суммы денежных лимитов");
		}
	}

	/** Рассчитывает денежные эквиваленты всех лимитов. */
	private Map<Category, BigDecimal> calculateAmounts(List<Category> categories, BigDecimal budgetAmount) {

		Map<Category, BigDecimal> amounts = new HashMap<>();

		if (categories.isEmpty()) {
			return amounts;
		}

		// Денежные лимиты уже выражены в рублях.
		if (categories.getFirst().getLimitTypeId() == LimitType.AMOUNT.getId()) {

			for (Category category : categories) {
				amounts.put(category, category.getLimitValue());
			}

			return amounts;
		}

		Map<Category, BigDecimal> remainders = new HashMap<>();

		BigDecimal exactTotal = BigDecimal.ZERO;
		BigDecimal roundedTotal = BigDecimal.ZERO;

		// Сначала округляем точные значения вниз.
		for (Category category : categories) {
			BigDecimal exact = budgetAmount.multiply(category.getLimitValue()).movePointLeft(2);

			BigDecimal rounded = exact.setScale(2, RoundingMode.DOWN);

			amounts.put(category, rounded);

			remainders.put(category, exact.subtract(rounded));

			exactTotal = exactTotal.add(exact);
			roundedTotal = roundedTotal.add(rounded);
		}

		// Определяем количество нераспределённых копеек.
		int remaining = exactTotal
				.setScale(2, RoundingMode.HALF_UP)
				.subtract(roundedTotal)
				.movePointRight(2)
				.intValueExact();

		// Приоритет у большего остатка, при равенстве — меньший ID.
		List<Category> sorted = categories.stream()
				.sorted(Comparator.comparing((Category category) -> remainders.get(category))
						.reversed()
						.thenComparing(Category::getId))
				.toList();

		for (int i = 0; i < remaining; i++) {
			Category category = sorted.get(i);

			amounts.put(category, amounts.get(category).add(ONE_KOPECK));
		}

		return amounts;
	}

	/** Преобразует категорию и рассчитанные суммы в DTO ответа. */
	private CategoryResponse toResponse(Category category, BigDecimal limitAmount, BigDecimal spentAmount) {

		BigDecimal remainingAmount = limitAmount.subtract(spentAmount);

		return new CategoryResponse(
				category.getId().longValue(),
				category.getName(),
				category.getLimitTypeId(),
				category.getLimitValue(),
				limitAmount,
				spentAmount,
				remainingAmount);
	}

	/** Итог и суммы по категориям получаем из одного снимка операций. */
	BudgetSummary summarize(BudgetContext budget, List<Category> categories) {
		Map<Category, BigDecimal> amounts = calculateAmounts(categories, budget.totalAmount());
		Map<Integer, BigDecimal> spentByCategory = new HashMap<>();
		BigDecimal total = BigDecimal.ZERO;
		for (var row : loadSpent(budget)) {
			total = total.add(row.getSpentAmount());
			if (row.getCategoryId() != null) {
				spentByCategory.put(row.getCategoryId(), row.getSpentAmount());
			}
		}

		List<CategoryResponse> responses = categories.stream()
				.map(category -> toResponse(
						category,
						amounts.get(category),
						spentByCategory.getOrDefault(category.getId(), BigDecimal.ZERO)))
				.toList();
		return new BudgetSummary(total, responses);
	}

	/** UTC-границы периода вычисляются из месяца, уже полученного под блокировкой. */
	private List<CategoryRepository.CategorySpent> loadSpent(BudgetContext budget) {
		return categoryRepository.findSpentByBudget(
				budget.userId(),
				budget.budgetId(),
				TransactionDates.startOfDayUtc(budget.month().atDay(1), operationsZone),
				TransactionDates.startOfDayUtc(budget.month().plusMonths(1).atDay(1), operationsZone));
	}

	public record BudgetSummary(BigDecimal spentAmount, List<CategoryResponse> categories) {}
}
