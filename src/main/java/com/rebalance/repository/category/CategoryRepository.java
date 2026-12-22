package com.rebalance.repository.category;

import com.rebalance.entity.category.Category;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Репозиторий категорий расходов */
public interface CategoryRepository extends JpaRepository<Category, Integer> {

	/** Возвращает категории бюджета */
	List<Category> findAllByBudgetId(Integer budgetId);

	/** Находит категорию внутри указанного бюджета */
	Optional<Category> findByIdAndBudgetId(Integer id, Integer budgetId);

	/** Проверяет уникальность названия */
	boolean existsByBudgetIdAndNameIgnoreCase(Integer budgetId, String name);

	/** Проверяет уникальность названия при изменении категории */
	boolean existsByBudgetIdAndNameIgnoreCaseAndIdNot(Integer budgetId, String name, Integer id);

	/** Возвращает сумму лимитов указанного типа */
	@Query("""
			SELECT COALESCE(SUM(c.limitValue), 0)
			FROM Category c
			WHERE c.budgetId = :budgetId
				AND c.limitTypeId = :limitTypeId
			""")
	BigDecimal sumLimits(@Param("budgetId") Integer budgetId, @Param("limitTypeId") Integer limitTypeId);

	/** Рублевые расходы за единый календарный период, включая операции без категории. */
	@Query(value = """
			SELECT c.category_id AS "categoryId",
				SUM(CASE WHEN tt.name = 'PURCHASE' THEN t.amount ELSE -t.amount END) AS "spentAmount"
			FROM transaction t
			JOIN transaction_type tt ON tt.id = t.transaction_type_id
			JOIN transaction_source ts ON ts.id = t.source_id
			JOIN budget b ON b.budget_id = :budgetId AND b.user_id = :userId
			LEFT JOIN category c ON c.category_id = t.category_id
				AND c.budget_id = b.budget_id AND t.budget_id = b.budget_id
			LEFT JOIN bank_account a ON a.account_id = CASE
				WHEN tt.name = 'PURCHASE' THEN t.source_account_id ELSE t.destination_account_id END
				AND a.user_id = t.user_id
			WHERE t.user_id = :userId
				AND t.transaction_date >= :fromUtc AND t.transaction_date < :toUtc
				AND tt.name IN ('PURCHASE', 'REFUND')
				AND (a.currency = 'RUB' OR (ts.name = 'MANUAL' AND
					(CASE WHEN tt.name = 'PURCHASE' THEN t.source_account_id
						ELSE t.destination_account_id END) IS NULL))
			GROUP BY c.category_id
			""", nativeQuery = true)
	List<CategorySpent> findSpentByBudget(
			@Param("userId") Integer userId,
			@Param("budgetId") Integer budgetId,
			@Param("fromUtc") LocalDateTime fromUtc,
			@Param("toUtc") LocalDateTime toUtc);

	/** Результат расчёта расходов категории. */
	interface CategorySpent {
		Integer getCategoryId();

		BigDecimal getSpentAmount();
	}
}
