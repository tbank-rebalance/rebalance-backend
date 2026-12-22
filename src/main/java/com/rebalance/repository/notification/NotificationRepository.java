package com.rebalance.repository.notification;

import com.rebalance.dto.response.notification.NotificationResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Хранит уведомления с учетом владельца и уникальности порога. */
@Repository
public class NotificationRepository {

	private final JdbcClient jdbcClient;

	public NotificationRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/** Атомарно создает уведомление, если категория принадлежит пользователю и порог еще не отмечен. */
	public Optional<NotificationResponse> insertIfAbsent(int userId, int budgetId, int categoryId, int threshold) {
		return jdbcClient
				.sql("""
				INSERT INTO notification (user_id, budget_id, category_id, threshold_percent, message, created_at)
				SELECT b.user_id, b.budget_id, c.category_id, :threshold,
					'Достигнуто ' || CAST(:threshold AS text) || '% лимита категории «' || c.name || '»',
					CURRENT_TIMESTAMP AT TIME ZONE 'UTC'
				FROM budget b
				JOIN category c ON c.budget_id = b.budget_id
				WHERE b.user_id = :userId AND b.budget_id = :budgetId AND c.category_id = :categoryId
				ON CONFLICT ON CONSTRAINT uq_notification_threshold DO NOTHING
				RETURNING notification_id, budget_id, category_id, threshold_percent, message,
					is_read, created_at, push_sent_at
				""")
				.param("userId", userId)
				.param("budgetId", budgetId)
				.param("categoryId", categoryId)
				.param("threshold", threshold)
				.query((row, rowNumber) -> map(row))
				.optional();
	}

	/** Возвращает уведомления только указанного пользователя. */
	public List<NotificationResponse> findByUserId(int userId, long offset, int limit) {
		return jdbcClient
				.sql("""
				SELECT notification_id, budget_id, category_id, threshold_percent, message,
					is_read, created_at, push_sent_at
				FROM notification
				WHERE user_id = :userId
				ORDER BY created_at DESC, notification_id DESC
				LIMIT :limit OFFSET :offset
				""")
				.param("userId", userId)
				.param("limit", limit)
				.param("offset", offset)
				.query((row, rowNumber) -> map(row))
				.list();
	}

	/** Повторная отметка прочитанного уведомления сохраняет прежнее время изменения. */
	public Optional<NotificationResponse> markRead(int userId, int notificationId) {
		return jdbcClient
				.sql("""
				UPDATE notification
				SET is_read = true,
					updated_at = CASE WHEN is_read THEN updated_at ELSE CURRENT_TIMESTAMP AT TIME ZONE 'UTC' END
				WHERE user_id = :userId AND notification_id = :notificationId
				RETURNING notification_id, budget_id, category_id, threshold_percent, message,
					is_read, created_at, push_sent_at
				""")
				.param("userId", userId)
				.param("notificationId", notificationId)
				.query((row, rowNumber) -> map(row))
				.optional();
	}

	/** Фиксирует успешную отправку push, только если она еще не зафиксирована. */
	public void markPushSent(int userId, int notificationId) {
		jdbcClient
				.sql("""
				UPDATE notification
				SET push_sent_at = CURRENT_TIMESTAMP AT TIME ZONE 'UTC',
					updated_at = CURRENT_TIMESTAMP AT TIME ZONE 'UTC'
				WHERE user_id = :userId AND notification_id = :notificationId AND push_sent_at IS NULL
				""")
				.param("userId", userId)
				.param("notificationId", notificationId)
				.update();
	}

	private static NotificationResponse map(ResultSet row) throws SQLException {
		return new NotificationResponse(
				row.getInt("notification_id"),
				row.getInt("budget_id"),
				row.getInt("category_id"),
				row.getInt("threshold_percent"),
				row.getString("message"),
				row.getBoolean("is_read"),
				row.getObject("created_at", LocalDateTime.class),
				row.getObject("push_sent_at", LocalDateTime.class));
	}
}
