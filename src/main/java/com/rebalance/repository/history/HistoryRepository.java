package com.rebalance.repository.history;

import com.rebalance.dto.response.history.HistoryCursor;
import com.rebalance.dto.response.history.HistoryResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Читает сохраненную историю только в пределах владельца. */
@Repository
public class HistoryRepository {

	private final JdbcClient jdbcClient;
	private final ObjectMapper objectMapper;

	public HistoryRepository(JdbcClient jdbcClient, ObjectMapper objectMapper) {
		this.jdbcClient = jdbcClient;
		this.objectMapper = objectMapper;
	}

	/** Возвращает записи владельца строго старше курсора в порядке убывания ключа. */
	public List<HistoryResponse> findByUserId(int userId, HistoryCursor cursor, int limit) {
		String sql = """
				SELECT history_id, entity_type, entity_id, action, old_values, new_values, created_at
				FROM change_history
				WHERE user_id = :userId
				""" + (cursor == null ? "" : """
				AND (created_at, history_id) < (:createdAt, :historyId)
				""") + """
				ORDER BY created_at DESC, history_id DESC
				LIMIT :limit
				""";
		var query = jdbcClient.sql(sql).param("userId", userId).param("limit", limit);
		if (cursor != null) {
			query = query.param("createdAt", cursor.createdAt()).param("historyId", cursor.historyId());
		}
		return query.query((row, rowNumber) -> map(row)).list();
	}

	private HistoryResponse map(ResultSet row) throws SQLException {
		return new HistoryResponse(
				row.getInt("history_id"),
				HistoryResponse.EntityType.valueOf(row.getString("entity_type")),
				row.getInt("entity_id"),
				HistoryResponse.Action.valueOf(row.getString("action")),
				readValues(row.getString("old_values")),
				readValues(row.getString("new_values")),
				row.getObject("created_at", LocalDateTime.class));
	}

	/** SQL NULL означает отсутствие снимка до создания или после удаления. */
	private JsonNode readValues(String values) {
		return values == null ? null : objectMapper.readTree(values);
	}
}
