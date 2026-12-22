package com.rebalance.repository.transaction;

import com.rebalance.domain.budget.BudgetContext;
import com.rebalance.domain.transaction.TransactionDates;
import com.rebalance.dto.request.transaction.TransactionFilter;
import com.rebalance.dto.request.transaction.TransactionType;
import com.rebalance.dto.response.transaction.TransactionResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Читает и обновляет банковские операции с ограничением по владельцу. */
@Repository
public class TransactionRepository {

	private final JdbcClient jdbcClient;
	private final ZoneId operationsZone;

	/** Создаёт репозиторий банковских операций. */
	public TransactionRepository(JdbcClient jdbcClient, @Value("${transactions.time-zone}") ZoneId operationsZone) {
		this.jdbcClient = jdbcClient;
		this.operationsZone = operationsZone;
	}

	/** Возвращает ограниченную выборку операций владельца с учётом фильтров. */
	public List<TransactionResponse> findTransactions(int userId, TransactionFilter filter, long offset, int limit) {
		LocalDateTime fromUtc =
				filter.from() == null ? null : TransactionDates.startOfDayUtc(filter.from(), operationsZone);
		LocalDateTime toUtc = filter.to() == null
				? null
				: TransactionDates.startOfDayUtc(filter.to().plusDays(1), operationsZone);
		String sql = """
				SELECT t.transaction_id, t.transaction_date, t.amount, tt.name AS type, t.category_id, t.description
				FROM transaction t
				JOIN transaction_type tt ON tt.id = t.transaction_type_id
				WHERE t.user_id = :userId
				AND (CAST(:from AS timestamp) IS NULL OR t.transaction_date >= CAST(:from AS timestamp))
				AND (CAST(:to AS timestamp) IS NULL OR t.transaction_date < CAST(:to AS timestamp))
				AND (CAST(:categoryId AS integer) IS NULL OR t.category_id = :categoryId)
				AND (CAST(:type AS text) IS NULL OR tt.name = :type)
				ORDER BY t.transaction_date DESC, t.transaction_id DESC
				LIMIT :limit OFFSET :offset
				""";
		return jdbcClient
				.sql(sql)
				.param("userId", userId)
				.param("from", fromUtc)
				.param("to", toUtc)
				.param("categoryId", filter.categoryId())
				.param("type", filter.type() == null ? null : filter.type().name())
				.param("offset", offset)
				.param("limit", limit)
				.query((row, rowNumber) -> mapTransaction(row))
				.list();
	}

	/** Назначает категорию бюджета владельца за календарный месяц операции. */
	@Transactional
	public Optional<CategoryAssignment> updateCategory(int userId, int transactionId, int categoryId) {
		Optional<BudgetContext> locked = lockCategoryBudget(userId, categoryId);
		if (locked.isEmpty()) {
			return Optional.empty();
		}
		BudgetContext budget = locked.get();
		YearMonth period = budget.month();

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
				AND b.budget_id = :budgetId
				AND t.transaction_date >= :fromUtc
				AND t.transaction_date < :toUtc
				AND b.user_id = t.user_id
				AND tt.id = t.transaction_type_id
				RETURNING t.transaction_id, t.transaction_date, t.amount, tt.name AS type, t.category_id, t.description
				""")
				.param("transactionId", transactionId)
				.param("userId", userId)
				.param("categoryId", categoryId)
				.param("budgetId", budget.budgetId())
				.param("fromUtc", TransactionDates.startOfDayUtc(period.atDay(1), operationsZone))
				.param(
						"toUtc",
						TransactionDates.startOfDayUtc(period.plusMonths(1).atDay(1), operationsZone))
				.query((row, rowNumber) -> new CategoryAssignment(mapTransaction(row), budget))
				.optional();
	}

	/** Возвращает данные бюджета и удерживает блокировку до завершения назначения категории. */
	private Optional<BudgetContext> lockCategoryBudget(int userId, int categoryId) {
		return jdbcClient
				.sql("""
				SELECT b.budget_id, b.month, b.total_amount
				FROM budget b
				JOIN category c ON c.budget_id = b.budget_id
				WHERE b.user_id = :userId AND c.category_id = :categoryId
				FOR UPDATE OF b
				""")
				.param("userId", userId)
				.param("categoryId", categoryId)
				.query((row, rowNumber) -> new BudgetContext(
						userId,
						row.getInt("budget_id"),
						YearMonth.from(row.getObject("month", LocalDate.class)),
						row.getBigDecimal("total_amount")))
				.optional();
	}

	/** Результат назначения вместе с данными защищенного бюджета. */
	public record CategoryAssignment(TransactionResponse transaction, BudgetContext budget) {}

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
