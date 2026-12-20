package com.rebalance.repository.transaction;

import com.rebalance.dto.request.transaction.TransactionFilter;
import com.rebalance.dto.request.transaction.TransactionType;
import com.rebalance.dto.response.transaction.TransactionResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Читает и обновляет банковские операции с ограничением по владельцу. */
@Repository
public class TransactionRepository {

	private final JdbcClient jdbcClient;
	private final ZoneId bankZone;

	/** Создаёт репозиторий банковских операций. */
	public TransactionRepository(JdbcClient jdbcClient, @Value("${pseudobank.time-zone}") ZoneId bankZone) {
		this.jdbcClient = jdbcClient;
		this.bankZone = bankZone;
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

	/** Назначает категорию из того же бюджета владельца и возвращает обновлённую операцию. */
	public Optional<TransactionResponse> updateCategory(int userId, int transactionId, int categoryId) {
		return jdbcClient
				.sql("""
				UPDATE transaction t
				SET budget_id = b.budget_id,
					category_id = c.category_id,
					classification_method_id = (SELECT id FROM classification_method WHERE name = 'MANUAL')
				FROM category c, budget b, transaction_type tt
				WHERE t.transaction_id = :transactionId
				AND t.user_id = :userId
				AND c.category_id = :categoryId
				AND b.budget_id = c.budget_id
				AND (t.budget_id = b.budget_id OR (t.budget_id IS NULL
					AND b.month = date_trunc('month',
						(t.transaction_date AT TIME ZONE 'UTC') AT TIME ZONE :bankZone)::date))
				AND b.user_id = t.user_id
				AND tt.id = t.transaction_type_id
				RETURNING t.transaction_id, t.transaction_date, t.amount, tt.name AS type, t.category_id, t.description
				""")
				.param("transactionId", transactionId)
				.param("userId", userId)
				.param("categoryId", categoryId)
				.param("bankZone", bankZone.getId())
				.query((row, rowNumber) -> mapTransaction(row))
				.optional();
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
