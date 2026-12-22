package com.rebalance.repository.transaction;

import com.rebalance.domain.transaction.ClassificationRule;
import com.rebalance.dto.request.transaction.ClassificationRuleRequest;
import com.rebalance.dto.response.transaction.ClassificationRuleResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Репозиторий правил автоматической классификации транзакций. */
@Repository
public class ClassificationRuleRepository {

	private final JdbcClient jdbcClient;

	public ClassificationRuleRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/** Проверяет принадлежность бюджета пользователю. */
	public boolean existsOwnedBudget(int userId, int budgetId) {
		return jdbcClient
				.sql("""
				SELECT EXISTS (
					SELECT 1
					FROM budget
					WHERE user_id = :userId
					AND budget_id = :budgetId
				)
				""")
				.param("userId", userId)
				.param("budgetId", budgetId)
				.query(Boolean.class)
				.single();
	}

	/** Блокирует бюджет пользователя перед изменением правил. */
	public boolean lockOwnedBudget(int userId, int budgetId) {
		return jdbcClient
				.sql("""
				SELECT budget_id
				FROM budget
				WHERE user_id = :userId
				AND budget_id = :budgetId
				FOR UPDATE
				""")
				.param("userId", userId)
				.param("budgetId", budgetId)
				.query(Integer.class)
				.optional()
				.isPresent();
	}

	/** Возвращает активные правила для автоматической классификации. */
	public List<ClassificationRule> findActiveRules(int userId, int budgetId) {

		return jdbcClient
				.sql("""
				SELECT r.category_id,
					r.merchant_pattern,
					r.mcc,
					r.keyword_pattern,
					r.priority
				FROM classification_rule r
				JOIN budget b ON b.budget_id = r.budget_id
				WHERE b.user_id = :userId
				AND r.budget_id = :budgetId
				AND r.is_active = true
				ORDER BY r.priority, r.rule_id
				""")
				.param("userId", userId)
				.param("budgetId", budgetId)
				.query((row, rowNumber) -> new ClassificationRule(
						row.getInt("category_id"),
						row.getString("merchant_pattern"),
						row.getString("mcc"),
						row.getString("keyword_pattern"),
						row.getInt("priority")))
				.list();
	}

	/** Возвращает все правила бюджета, включая неактивные. */
	public List<ClassificationRuleResponse> findAllRules(int userId, int budgetId) {

		return jdbcClient
				.sql("""
				SELECT r.rule_id,
					r.budget_id,
					r.category_id,
					r.merchant_pattern,
					r.mcc,
					r.keyword_pattern,
					r.priority,
					r.is_active
				FROM classification_rule r
				JOIN budget b ON b.budget_id = r.budget_id
				WHERE b.user_id = :userId
				AND r.budget_id = :budgetId
				ORDER BY r.priority, r.rule_id
				""")
				.param("userId", userId)
				.param("budgetId", budgetId)
				.query(ClassificationRuleRepository::mapRule)
				.list();
	}

	/** Создаёт правило для категории бюджета пользователя. */
	public Optional<ClassificationRuleResponse> createRule(
			int userId, int budgetId, ClassificationRuleRequest request) {

		return jdbcClient
				.sql("""
				INSERT INTO classification_rule (
					budget_id,
					category_id,
					merchant_pattern,
					mcc,
					keyword_pattern,
					priority,
					is_active
				)
				SELECT b.budget_id,
					c.category_id,
					:merchantPattern,
					:mcc,
					:keywordPattern,
					:priority,
					:active
				FROM budget b
				JOIN category c ON c.budget_id = b.budget_id
				WHERE b.user_id = :userId
				AND b.budget_id = :budgetId
				AND c.category_id = :categoryId
				RETURNING rule_id,
						budget_id,
						category_id,
						merchant_pattern,
						mcc,
						keyword_pattern,
						priority,
						is_active
				""")
				.param("userId", userId)
				.param("budgetId", budgetId)
				.param("categoryId", request.categoryId())
				.param("merchantPattern", request.merchantPattern(), Types.VARCHAR)
				.param("mcc", request.mcc(), Types.VARCHAR)
				.param("keywordPattern", request.keywordPattern(), Types.VARCHAR)
				.param("priority", request.priority())
				.param("active", request.active())
				.query(ClassificationRuleRepository::mapRule)
				.optional();
	}

	/** Изменяет существующее правило бюджета пользователя. */
	public Optional<ClassificationRuleResponse> updateRule(
			int userId, int budgetId, int ruleId, ClassificationRuleRequest request) {

		return jdbcClient
				.sql("""
				UPDATE classification_rule r
				SET category_id = c.category_id,
					merchant_pattern = :merchantPattern,
					mcc = :mcc,
					keyword_pattern = :keywordPattern,
					priority = :priority,
					is_active = :active,
					updated_at = CURRENT_TIMESTAMP
				FROM budget b, category c
				WHERE r.rule_id = :ruleId
				AND r.budget_id = :budgetId
				AND b.budget_id = r.budget_id
				AND b.user_id = :userId
				AND c.category_id = :categoryId
				AND c.budget_id = b.budget_id
				RETURNING r.rule_id,
						r.budget_id,
						r.category_id,
						r.merchant_pattern,
						r.mcc,
						r.keyword_pattern,
						r.priority,
						r.is_active
				""")
				.param("userId", userId)
				.param("budgetId", budgetId)
				.param("ruleId", ruleId)
				.param("categoryId", request.categoryId())
				.param("merchantPattern", request.merchantPattern(), Types.VARCHAR)
				.param("mcc", request.mcc(), Types.VARCHAR)
				.param("keywordPattern", request.keywordPattern(), Types.VARCHAR)
				.param("priority", request.priority())
				.param("active", request.active())
				.query(ClassificationRuleRepository::mapRule)
				.optional();
	}

	/** Удаляет правило бюджета пользователя. */
	public int deleteRule(int userId, int budgetId, int ruleId) {
		return jdbcClient
				.sql("""
				DELETE FROM classification_rule r
				USING budget b
				WHERE r.rule_id = :ruleId
				AND r.budget_id = :budgetId
				AND b.budget_id = r.budget_id
				AND b.user_id = :userId
				""")
				.param("userId", userId)
				.param("budgetId", budgetId)
				.param("ruleId", ruleId)
				.update();
	}

	/** Преобразует строку базы данных в DTO ответа. */
	private static ClassificationRuleResponse mapRule(ResultSet row, int rowNumber) throws SQLException {

		return new ClassificationRuleResponse(
				row.getInt("rule_id"),
				row.getInt("budget_id"),
				row.getInt("category_id"),
				row.getString("merchant_pattern"),
				row.getString("mcc"),
				row.getString("keyword_pattern"),
				row.getInt("priority"),
				row.getBoolean("is_active"));
	}
}
