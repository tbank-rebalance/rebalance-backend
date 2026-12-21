package com.rebalance.repository.transaction;

import com.rebalance.domain.transaction.BankOperation;
import java.sql.Types;
import java.time.YearMonth;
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

	/** Возвращает число добавленных строк. Повторный внешний ID даёт ноль. */
	public int insertIfAbsent(int userId, BankOperation operation) {
		return insertIfAbsent(userId, operation, null);
	}

	/** Привязывает банковскую операцию к существующему бюджету выбранного месяца. */
	public int insertIfAbsent(int userId, BankOperation operation, YearMonth month) {
		return jdbcClient
				.sql("""
				INSERT INTO transaction (
					user_id, budget_id, external_transaction_id, amount, transaction_type_id, transaction_date,
					source_id, classification_method_id, source_account_id, destination_account_id,
					merchant, mcc, description
				) VALUES (
					:userId, (SELECT budget_id FROM budget WHERE user_id = :userId AND month = :budgetMonth),
					:externalId, :amount, (SELECT id FROM transaction_type WHERE name = :type), :date,
					(SELECT id FROM transaction_source WHERE name = 'BANK_IMPORT'),
					(SELECT id FROM classification_method WHERE name = 'UNCLASSIFIED'),
					:sourceAccountId, :destinationAccountId, :merchant, :mcc, :description
				)
				ON CONFLICT (user_id, source_id, external_transaction_id)
					WHERE external_transaction_id IS NOT NULL
				DO NOTHING
				""")
				.param("userId", userId)
				.param("budgetMonth", month == null ? null : month.atDay(1), Types.DATE)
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
