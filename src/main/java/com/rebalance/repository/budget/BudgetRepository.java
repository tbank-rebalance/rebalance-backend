package com.rebalance.repository.budget;

import com.rebalance.entity.budget.Budget;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/*Репозиторий для работы с месячными бюджетами пользователей*/
public interface BudgetRepository extends JpaRepository<Budget, Integer> {
	/*Проверяет существование бюджета пользователя на выбранный месяц*/
	boolean existsByUserIdAndMonth(Integer userId, LocalDate month);

	/*Возвращает бюджет пользователя по его идентификатору*/
	Optional<Budget> findByIdAndUserId(Integer id, Integer userId);

	/*Возвращает бюджет пользователя на выбранный месяц*/
	Optional<Budget> findByUserIdAndMonth(Integer userId, LocalDate month);
}
