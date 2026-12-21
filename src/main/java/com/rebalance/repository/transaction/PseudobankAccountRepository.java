package com.rebalance.repository.transaction;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Хранит привязки владельцев и локальные счета псевдобанка. */
@Repository
public class PseudobankAccountRepository {

	private final JdbcClient jdbcClient;

	/** Создаёт репозиторий счетов. */
	public PseudobankAccountRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/** Возвращает привязку к владельцу в псевдобанке. */
	public Optional<String> findOwner(int userId) {
		return jdbcClient
				.sql("SELECT owner_id FROM pseudobank_owner_link WHERE user_id = :userId")
				.param("userId", userId)
				.query(String.class)
				.optional();
	}

	/** Проверяет, что привязка всё ещё действует, и удерживает её до завершения записи. */
	public boolean lockOwner(int userId, String ownerId) {
		return jdbcClient
				.sql("""
				SELECT owner_id FROM pseudobank_owner_link WHERE user_id = :userId AND owner_id = :ownerId FOR SHARE
				""")
				.param("userId", userId)
				.param("ownerId", ownerId)
				.query(String.class)
				.optional()
				.isPresent();
	}

	/** Создаёт счёт или возвращает существующий с той же валютой. */
	public Optional<Integer> findOrCreate(int userId, String externalId, String currency) {
		return jdbcClient
				.sql("""
				INSERT INTO bank_account (user_id, bank_name, external_account_id, currency)
				VALUES (:userId, 'rebalance-pseudobank', :externalId, :currency)
				ON CONFLICT (user_id, bank_name, external_account_id) WHERE external_account_id IS NOT NULL
				DO UPDATE SET external_account_id = EXCLUDED.external_account_id
				WHERE bank_account.currency = EXCLUDED.currency
				RETURNING account_id
				""")
				.param("userId", userId)
				.param("externalId", externalId)
				.param("currency", currency)
				.query(Integer.class)
				.optional();
	}
}
