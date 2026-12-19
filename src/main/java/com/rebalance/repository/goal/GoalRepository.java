package com.rebalance.repository.goal;

import com.rebalance.dto.request.goal.SaveGoalRequest;
import com.rebalance.dto.response.goal.GoalResponse;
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

	private static final String GOAL_FIELDS = """
			goal_id, title, target_amount, current_amount, deadline,
			(SELECT name FROM goal_status WHERE id = savings_goal.status_id) AS status
			""";

	private final JdbcClient jdbc;

	/** Создаёт репозиторий целей. */
	public GoalRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Создаёт активную цель с нулевой суммой накоплений. */
	public GoalResponse create(int userId, SaveGoalRequest request) {
		return jdbc.sql("""
				INSERT INTO savings_goal (user_id, title, target_amount, deadline, status_id)
				VALUES (:userId, :title, :targetAmount, :deadline, (SELECT id FROM goal_status WHERE name = 'ACTIVE'))
				RETURNING
				""" + GOAL_FIELDS)
				.param("userId", userId)
				.param("title", request.title().strip())
				.param("targetAmount", request.targetAmount())
				.param("deadline", request.deadline())
				.query(GoalRepository::mapGoal)
				.single();
	}

	/** Возвращает цели пользователя, начиная с последней созданной. */
	public List<GoalResponse> findAll(int userId) {
		return jdbc.sql("SELECT " + GOAL_FIELDS + " FROM savings_goal WHERE user_id = :userId ORDER BY goal_id DESC")
				.param("userId", userId)
				.query(GoalRepository::mapGoal)
				.list();
	}

	/** Ищет цель по идентификатору и владельцу. */
	public Optional<GoalResponse> find(int userId, int goalId) {
		return jdbc.sql("SELECT " + GOAL_FIELDS + " FROM savings_goal WHERE user_id = :userId AND goal_id = :goalId")
				.param("userId", userId)
				.param("goalId", goalId)
				.query(GoalRepository::mapGoal)
				.optional();
	}

	/** Обновляет только редактируемые поля цели. */
	public Optional<GoalResponse> update(int userId, int goalId, SaveGoalRequest request, LocalDateTime updatedAt) {
		return jdbc.sql("""
				UPDATE savings_goal
				SET title = :title, target_amount = :targetAmount, deadline = :deadline, updated_at = :updatedAt
				WHERE user_id = :userId AND goal_id = :goalId
				RETURNING
				""" + GOAL_FIELDS)
				.param("userId", userId)
				.param("goalId", goalId)
				.param("title", request.title().strip())
				.param("targetAmount", request.targetAmount())
				.param("deadline", request.deadline())
				.param("updatedAt", updatedAt)
				.query(GoalRepository::mapGoal)
				.optional();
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
	private static GoalResponse mapGoal(ResultSet row, int rowNumber) throws SQLException {
		return new GoalResponse(
				row.getInt("goal_id"),
				row.getString("title"),
				row.getBigDecimal("target_amount"),
				row.getBigDecimal("current_amount"),
				row.getObject("deadline", LocalDate.class),
				row.getString("status"));
	}
}
