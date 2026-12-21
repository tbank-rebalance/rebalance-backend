package com.rebalance.repository.goal;

import com.rebalance.domain.goal.Goal;
import com.rebalance.dto.request.goal.SaveGoalRequest;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Читает и изменяет цели только в пределах указанного владельца. */
@Repository
public class GoalRepository {

	private static final String GOAL_FIELDS = "goal_id, title, target_amount, current_amount, deadline";

	private final JdbcClient jdbc;

	/** Создаёт репозиторий целей. */
	public GoalRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Создаёт цель с нулевой суммой накоплений. */
	public Goal create(int userId, SaveGoalRequest request, String status) {
		return jdbc.sql("""
				INSERT INTO savings_goal (user_id, title, target_amount, deadline, status_id)
				VALUES (:userId, :title, :targetAmount, :deadline, (SELECT id FROM goal_status WHERE name = :status))
				RETURNING
				""" + GOAL_FIELDS)
				.param("userId", userId)
				.param("title", request.title().strip())
				.param("targetAmount", request.targetAmount())
				.param("deadline", request.deadline())
				.param("status", status)
				.query(GoalRepository::mapGoal)
				.single();
	}

	/** Возвращает цели пользователя, начиная с последней созданной. */
	public List<Goal> findAll(int userId) {
		return jdbc.sql("SELECT " + GOAL_FIELDS + " FROM savings_goal WHERE user_id = :userId ORDER BY goal_id DESC")
				.param("userId", userId)
				.query(GoalRepository::mapGoal)
				.list();
	}

	/** Ищет цель по идентификатору и владельцу. */
	public Optional<Goal> find(int userId, int goalId) {
		return find(userId, goalId, false);
	}

	/** Блокирует цель владельца до завершения транзакции пополнения. */
	public Optional<Goal> lock(int userId, int goalId) {
		return find(userId, goalId, true);
	}

	private Optional<Goal> find(int userId, int goalId, boolean lock) {
		return jdbc.sql("SELECT " + GOAL_FIELDS + " FROM savings_goal WHERE user_id = :userId AND goal_id = :goalId"
						+ (lock ? " FOR UPDATE" : ""))
				.param("userId", userId)
				.param("goalId", goalId)
				.query(GoalRepository::mapGoal)
				.optional();
	}

	/** Обновляет только редактируемые поля цели. */
	public Optional<Goal> update(int userId, int goalId, SaveGoalRequest request, LocalDateTime updatedAt) {
		return jdbc.sql("""
				UPDATE savings_goal
				SET title = :title, target_amount = :targetAmount, deadline = :deadline, updated_at = :updatedAt,
					status_id = (SELECT id FROM goal_status WHERE name = CASE
						WHEN current_amount >= :targetAmount THEN 'COMPLETED'
						WHEN :deadline <= :today THEN 'EXPIRED' ELSE 'ACTIVE' END)
				WHERE user_id = :userId AND goal_id = :goalId
				RETURNING
				""" + GOAL_FIELDS)
				.param("userId", userId)
				.param("goalId", goalId)
				.param("title", request.title().strip())
				.param("targetAmount", request.targetAmount())
				.param("deadline", request.deadline())
				.param("updatedAt", updatedAt)
				.param("today", updatedAt.toLocalDate())
				.query(GoalRepository::mapGoal)
				.optional();
	}

	/** Регистрирует пополнение, не записывая повторно уже использованный ключ. */
	public boolean insertContribution(int goalId, String key, BigDecimal amount) {
		return jdbc.sql("""
				INSERT INTO goal_contribution (goal_id, idempotency_key, amount)
				VALUES (:goalId, :key, :amount)
				ON CONFLICT (idempotency_key) DO NOTHING
				""")
						.param("goalId", goalId)
						.param("key", key)
						.param("amount", amount)
						.update()
				== 1;
	}

	/** Проверяет, что ключ использован для этой цели с той же суммой. */
	public boolean matchesContribution(int goalId, String key, BigDecimal amount) {
		return jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM goal_contribution
					WHERE idempotency_key = :key AND goal_id = :goalId AND amount = :amount)
				""")
				.param("goalId", goalId)
				.param("key", key)
				.param("amount", amount)
				.query(Boolean.class)
				.single();
	}

	/** Сохраняет баланс заблокированной цели. */
	public Goal updateBalance(int userId, int goalId, BigDecimal amount, String status, LocalDateTime updatedAt) {
		return jdbc.sql("""
				UPDATE savings_goal SET current_amount = :amount, updated_at = :updatedAt,
					status_id = (SELECT id FROM goal_status WHERE name = :status)
				WHERE user_id = :userId AND goal_id = :goalId
				RETURNING
				""" + GOAL_FIELDS)
				.param("userId", userId)
				.param("goalId", goalId)
				.param("amount", amount)
				.param("status", status)
				.param("updatedAt", updatedAt)
				.query(GoalRepository::mapGoal)
				.single();
	}

	/** Удаляет цель, если она принадлежит указанному пользователю. */
	public boolean delete(int userId, int goalId) {
		return jdbc.sql("DELETE FROM savings_goal WHERE user_id = :userId AND goal_id = :goalId")
						.param("userId", userId)
						.param("goalId", goalId)
						.update()
				== 1;
	}

	/** Преобразует строку результата в данные цели. */
	private static Goal mapGoal(ResultSet row, int rowNumber) throws SQLException {
		return new Goal(
				row.getInt("goal_id"),
				row.getString("title"),
				row.getBigDecimal("target_amount"),
				row.getBigDecimal("current_amount"),
				row.getObject("deadline", LocalDate.class));
	}
}
