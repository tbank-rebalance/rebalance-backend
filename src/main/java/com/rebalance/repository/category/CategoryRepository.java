package com.rebalance.repository.category;

import com.rebalance.entity.category.Category;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/*Репозиторий категорий расходов*/
public interface CategoryRepository extends JpaRepository<Category, Integer> {

	List<Category> findAllByBudgetId(Integer budgetId);

	Optional<Category> findByIdAndBudgetId(Integer id, Integer budgetId);

	boolean existsByBudgetIdAndNameIgnoreCase(Integer budgetId, String name);

	boolean existsByBudgetIdAndNameIgnoreCaseAndIdNot(Integer budgetId, String name, Integer id);

	/** Возвращает сумму лимитов указанного типа. */
	@Query("""
			SELECT COALESCE(SUM(c.limitValue), 0)
			FROM Category c
			WHERE c.budgetId = :budgetId
			AND c.limitTypeId = :limitTypeId
			""")
	BigDecimal sumLimits(@Param("budgetId") Integer budgetId, @Param("limitTypeId") Integer limitTypeId);
}
