package com.rebalance.repository.category;

import com.rebalance.entity.category.Category;
import java.math.BigDecimal;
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

	/** Возвращает фактические расходы категории */
	@Query(value = """
			SELECT COALESCE(SUM(
				CASE
					WHEN tt.name = 'PURCHASE' THEN t.amount
					WHEN tt.name = 'REFUND' THEN -t.amount
					ELSE 0
				END
			), 0)
			FROM transaction t
			JOIN transaction_type tt
				ON tt.id = t.transaction_type_id
			WHERE t.user_id = :userId
				AND t.budget_id = :budgetId
				AND t.category_id = :categoryId
			""", nativeQuery = true)
	BigDecimal sumSpent(
			@Param("userId") Integer userId,
			@Param("budgetId") Integer budgetId,
			@Param("categoryId") Integer categoryId);

	/** Возвращает фактические расходы по категориям бюджета, включая группу без категории. */
	@Query(value = """
			SELECT CASE WHEN t.budget_id IS NULL THEN NULL ELSE t.category_id END AS "categoryId",
				SUM(
					CASE
						WHEN tt.name = 'PURCHASE' THEN t.amount
						WHEN tt.name = 'REFUND' THEN -t.amount
						ELSE 0
					END
				) AS "spentAmount"
			FROM transaction t
			JOIN transaction_type tt
				ON tt.id = t.transaction_type_id
			JOIN budget b ON b.budget_id = :budgetId AND b.user_id = :userId
			WHERE t.user_id = :userId
			AND (t.budget_id = b.budget_id OR (
				t.budget_id IS NULL
				AND t.transaction_date >= (CAST(b.month AS timestamp) AT TIME ZONE :operationsZone) AT TIME ZONE 'UTC'
				AND t.transaction_date < ((b.month + INTERVAL '1 month') AT TIME ZONE :operationsZone) AT TIME ZONE 'UTC'
			))
			GROUP BY 1
			""", nativeQuery = true)
	List<CategorySpent> findSpentByBudget(
			@Param("userId") Integer userId,
			@Param("budgetId") Integer budgetId,
			@Param("operationsZone") String operationsZone);

	/** Результат расчёта расходов категории. */
	interface CategorySpent {
		Integer getCategoryId();

		BigDecimal getSpentAmount();
	}
}
