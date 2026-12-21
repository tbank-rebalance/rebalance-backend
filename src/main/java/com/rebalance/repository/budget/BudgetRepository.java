package com.rebalance.repository.budget;

import com.rebalance.entity.budget.Budget;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Репозиторий для работы с месячными бюджетами пользователей. */
public interface BudgetRepository extends JpaRepository<Budget, Integer> {
	/** Проверяет существование бюджета пользователя на выбранный месяц. */
	boolean existsByUserIdAndMonth(Integer userId, LocalDate month);

	/** Возвращает бюджет пользователя по его идентификатору. */
	@Lock(LockModeType.PESSIMISTIC_READ)
	Optional<Budget> findByIdAndUserId(Integer id, Integer userId);

	/** Возвращает бюджет пользователя на выбранный месяц. */
	@Lock(LockModeType.PESSIMISTIC_READ)
	Optional<Budget> findByUserIdAndMonth(Integer userId, LocalDate month);

	/** Сериализует изменение суммы с записью лимитов в CategoryService. */
	@Query(value = """
			SELECT * FROM budget
			WHERE budget_id = :id AND user_id = :userId
			FOR UPDATE
			""", nativeQuery = true)
	Optional<Budget> findForUpdate(@Param("id") Integer id, @Param("userId") Integer userId);
}
