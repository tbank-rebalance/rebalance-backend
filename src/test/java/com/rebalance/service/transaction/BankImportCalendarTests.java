package com.rebalance.service.transaction;

import static org.assertj.core.api.Assertions.assertThat;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.repository.transaction.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Проверяет объединение календарной привязки (#44) и классификации (#43). */
@SpringBootTest(properties = {"transactions.time-zone=+04:00", "pseudobank.time-zone=UTC"})
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@Transactional
class BankImportCalendarTests {

	@Autowired
	private BankImportService importer;

	@Autowired
	private TransactionRepository transactions;

	@Autowired
	private JdbcClient jdbc;

	@Test
	void classifiesEachOperationUsingRulesOfItsOwnCalendarMonth() {
		int userId = jdbc.sql("""
				INSERT INTO "user" (email, password_hash) VALUES (:email, 'test-hash') RETURNING user_id
				""")
				.param("email", UUID.randomUUID() + "@example.com")
				.query(Integer.class)
				.single();
		int accountId =
				jdbc.sql("""
				INSERT INTO bank_account (user_id, currency) VALUES (:userId, 'RUB') RETURNING account_id
				""").param("userId", userId).query(Integer.class).single();

		int november = createBudget(userId, LocalDate.of(2026, 11, 1));
		int december = createBudget(userId, LocalDate.of(2026, 12, 1));
		int novemberCategory = createCategory(november, "Ноябрь");
		int decemberCategory = createCategory(december, "Декабрь");
		int manualCategory = createCategory(december, "Другое");
		createRule(november, novemberCategory);
		createRule(december, decemberCategory);

		// В UTC обе операции совершены в ноябре, но при +04:00 вторая относится к декабрю.
		BankOperation before = operation("z-before", "2026-11-30T19:59:59", accountId);
		BankOperation after = operation("a-after", "2026-11-30T20:00:00", accountId);
		BankOperation noBudget = operation("no-budget", "2026-12-31T20:00:00", accountId);

		List<BankOperation> batch = List.of(after, noBudget, before);
		assertThat(importer.importOperations(userId, batch)).isEqualTo(new BankImportService.Result(3, 0));

		assertThat(findOperation(userId, before.externalId()))
				.containsEntry("budget_id", november)
				.containsEntry("category_id", novemberCategory)
				.containsEntry("method", "AUTO");
		var saved = findOperation(userId, after.externalId());
		assertThat(saved)
				.containsEntry("budget_id", december)
				.containsEntry("category_id", decemberCategory)
				.containsEntry("method", "AUTO");
		assertThat(findOperation(userId, noBudget.externalId()))
				.containsEntry("budget_id", null)
				.containsEntry("category_id", null)
				.containsEntry("method", "UNCLASSIFIED");

		int transactionId = ((Number) saved.get("transaction_id")).intValue();
		assertThat(transactions.updateCategory(userId, transactionId, novemberCategory))
				.isEmpty();
		assertThat(transactions.updateCategory(userId, transactionId, manualCategory))
				.isPresent();

		assertThat(importer.importOperations(userId, batch)).isEqualTo(new BankImportService.Result(0, 3));
		assertThat(findOperation(userId, after.externalId()))
				.containsEntry("budget_id", december)
				.containsEntry("category_id", manualCategory)
				.containsEntry("method", "MANUAL");
	}

	private int createBudget(int userId, LocalDate month) {
		return jdbc.sql("""
				INSERT INTO budget (user_id, month, total_amount)
				VALUES (:userId, :month, 1000)
				RETURNING budget_id
				""")
				.param("userId", userId)
				.param("month", month)
				.query(Integer.class)
				.single();
	}

	private int createCategory(int budgetId, String name) {
		return jdbc.sql("""
				INSERT INTO category (budget_id, name, limit_type_id, limit_value)
				VALUES (:budgetId, :name, 2, 100)
				RETURNING category_id
				""")
				.param("budgetId", budgetId)
				.param("name", name)
				.query(Integer.class)
				.single();
	}

	private void createRule(int budgetId, int categoryId) {
		jdbc.sql("""
				INSERT INTO classification_rule (budget_id, category_id, mcc, priority)
				VALUES (:budgetId, :categoryId, '5411', 10)
				""")
				.param("budgetId", budgetId)
				.param("categoryId", categoryId)
				.update();
	}

	private Map<String, Object> findOperation(int userId, String externalId) {
		return jdbc.sql("""
				SELECT t.transaction_id, t.budget_id, t.category_id, cm.name AS method
				FROM transaction t
				JOIN classification_method cm ON cm.id = t.classification_method_id
				WHERE t.user_id = :userId AND t.external_transaction_id = :externalId
				""")
				.param("userId", userId)
				.param("externalId", externalId)
				.query()
				.singleRow();
	}

	private static BankOperation operation(String id, String date, int accountId) {
		return new BankOperation(
				id,
				BigDecimal.TEN,
				BankOperation.Type.PURCHASE,
				LocalDateTime.parse(date),
				accountId,
				null,
				"Магазин",
				"5411",
				"Продукты");
	}
}
