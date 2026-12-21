package com.rebalance.repository.budget;

import static org.assertj.core.api.Assertions.assertThat;

import com.rebalance.TestcontainersConfiguration;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Проверяет выборку бюджета по владельцу и версию по умолчанию для вставок без JPA. */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
class BudgetRepositoryTest {
	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private BudgetRepository budgets;

	@Test
	void selectsOnlyTheOwnersBudgetForReadingAndUpdating() {
		int owner = newUser();
		int other = newUser();
		LocalDate month = LocalDate.of(2026, 12, 1);
		int id = jdbc.queryForObject("""
				INSERT INTO budget (user_id, month, total_amount) VALUES (?, ?, 1000)
				RETURNING budget_id
				""", Integer.class, owner, month);

		assertThat(budgets.findForUpdate(id, other)).isEmpty();
		assertThat(budgets.findByIdAndUserId(id, other)).isEmpty();
		assertThat(budgets.findByUserIdAndMonth(other, month)).isEmpty();
		assertThat(budgets.findForUpdate(id, owner).orElseThrow().getVersion()).isZero();
		assertThat(budgets.findByUserIdAndMonth(owner, month).orElseThrow().getId())
				.isEqualTo(id);
	}

	private int newUser() {
		return jdbc.queryForObject("""
				INSERT INTO "user" (email, password_hash) VALUES (?, 'unused') RETURNING user_id
				""", Integer.class, UUID.randomUUID() + "@example.com");
	}
}
