package com.rebalance.repository.transaction;

import com.rebalance.domain.budget.BudgetContext;
import com.rebalance.domain.transaction.BankOperation;
import java.sql.Types;
import java.time.YearMonth;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Записывает банковские операции, используя ограничение уникальности PostgreSQL. */
@Repository
public class BankOperationRepository {

	private final JdbcClient jdbcClient;

	/** Создаёт репозиторий банковского импорта. */
	public BankOperationRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/** Возвращает число указанных счетов, принадлежащих пользователю. */
	public long countOwnedAccounts(int userId, Set<Integer> accountIds) {
		return jdbcClient
				.sql("""
				SELECT count(*) FROM bank_account
				WHERE user_id = :userId AND account_id IN (:accountIds)
				""")
				.param("userId", userId)
				.param("accountIds", accountIds)
				.query(Long.class)
				.single();
	}

	/** Находит и блокирует бюджет пользователя на календарный месяц операции. */
	public Optional<BudgetContext> findAndLockBudget(int userId, YearMonth month) {
		return jdbcClient
				.sql("""
				SELECT budget_id, total_amount
				FROM budget
				WHERE user_id = :userId AND month = :month
				FOR UPDATE
				""")
				.param("userId", userId)
				.param("month", month.atDay(1))
				.query((row, rowNumber) ->
						new BudgetContext(userId, row.getInt("budget_id"), month, row.getBigDecimal("total_amount")))
				.optional();
	}

	/** Возвращает число добавленных строк. Повторный внешний ID даёт ноль. */
	public int insertIfAbsent(int userId, BankOperation operation, Integer budgetId, Integer categoryId) {
		String classificationMethod = categoryId == null ? "UNCLASSIFIED" : "AUTO";
		return jdbcClient
				.sql("""
				INSERT INTO transaction (
					user_id, budget_id, category_id, external_transaction_id,
					amount, transaction_type_id, transaction_date,
					source_id, classification_method_id, source_account_id,
					destination_account_id, merchant, mcc, description
				) VALUES (
					:userId, :budgetId, :categoryId,
					:externalId, :amount,
					(SELECT id FROM transaction_type WHERE name = :type), :date,
					(SELECT id FROM transaction_source WHERE name = 'BANK_IMPORT'),
					(SELECT id FROM classification_method WHERE name = :classificationMethod),
					:sourceAccountId, :destinationAccountId,
					:merchant, :mcc, :description
				)
				ON CONFLICT (user_id, source_id, external_transaction_id)
					WHERE external_transaction_id IS NOT NULL
				DO NOTHING
				""")
				.param("userId", userId)
				.param("budgetId", budgetId, Types.INTEGER)
				.param("categoryId", categoryId, Types.INTEGER)
				.param("classificationMethod", classificationMethod)
				.param("externalId", operation.externalId())
				.param("amount", operation.amount())
				.param("type", operation.type().name())
				.param("date", operation.date())
				.param("sourceAccountId", operation.sourceAccountId(), Types.INTEGER)
				.param("destinationAccountId", operation.destinationAccountId(), Types.INTEGER)
				.param("merchant", operation.merchant(), Types.VARCHAR)
				.param("mcc", operation.mcc(), Types.VARCHAR)
				.param("description", operation.description(), Types.VARCHAR)
				.update();
	}
}
