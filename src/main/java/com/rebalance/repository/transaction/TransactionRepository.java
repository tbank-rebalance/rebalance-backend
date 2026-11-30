package com.rebalance.repository.transaction;

import com.rebalance.dto.request.transaction.TransactionFilter;
import com.rebalance.dto.request.transaction.TransactionType;
import com.rebalance.dto.response.transaction.TransactionResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Читает и обновляет банковские операции с ограничением по владельцу. */
@Repository
public class TransactionRepository {

	private final JdbcClient jdbcClient;

	/** Создаёт репозиторий банковских операций. */
	public TransactionRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/** Возвращает ограниченную выборку операций владельца с учётом фильтров. */
	public List<TransactionResponse> findTransactions(int userId, TransactionFilter filter, long offset, int limit) {
		String sql = """
				SELECT t.transaction_id, t.transaction_date, t.amount, tt.name AS type, t.category_id, t.description
				FROM transaction t
				JOIN transaction_type tt ON tt.id = t.transaction_type_id
				WHERE t.user_id = :userId
				AND (CAST(:from AS date) IS NULL OR t.transaction_date >= CAST(:from AS date))
				AND (CAST(:to AS date) IS NULL OR t.transaction_date < CAST(:to AS date) + INTERVAL '1 day')
				AND (CAST(:categoryId AS integer) IS NULL OR t.category_id = :categoryId)
				AND (CAST(:type AS text) IS NULL OR tt.name = :type)
				ORDER BY t.transaction_date DESC, t.transaction_id DESC
				LIMIT :limit OFFSET :offset
				""";
		return jdbcClient
				.sql(sql)
				.param("userId", userId)
				.param("from", filter.from())
				.param("to", filter.to())
				.param("categoryId", filter.categoryId())
				.param("type", filter.type() == null ? null : filter.type().name())
				.param("offset", offset)
				.param("limit", limit)
				.query((row, rowNumber) -> mapTransaction(row))
				.list();
	}

	/** Преобразует SQL-строку в представление банковской операции. */
	private static TransactionResponse mapTransaction(ResultSet row) throws SQLException {
		return new TransactionResponse(
				row.getInt("transaction_id"),
				row.getObject("transaction_date", LocalDateTime.class),
				row.getBigDecimal("amount"),
				TransactionType.valueOf(row.getString("type")),
				row.getObject("category_id", Integer.class),
				row.getString("description"));
	}
}
