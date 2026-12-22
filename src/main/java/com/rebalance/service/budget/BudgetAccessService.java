package com.rebalance.service.budget;

import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.domain.budget.BudgetContext;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Проверяет владельца бюджета и получает его сумму и месяц одним запросом с блокировкой. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class BudgetAccessService {

	private final JdbcTemplate jdbcTemplate;

	public BudgetAccessService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public BudgetContext lockForUpdate(Integer userId, Integer budgetId) {
		return lock(userId, budgetId, true);
	}

	public BudgetContext lockForRead(Integer userId, Integer budgetId) {
		return lock(userId, budgetId, false);
	}

	private BudgetContext lock(Integer userId, Integer budgetId, boolean forUpdate) {
		if (userId == null || userId <= 0) {
			throw new UnauthorizedException();
		}
		if (budgetId == null || budgetId <= 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный идентификатор бюджета");
		}
		String sql = forUpdate ? """
				SELECT month, total_amount FROM budget
				WHERE budget_id = ? AND user_id = ?
				FOR UPDATE
				""" : """
				SELECT month, total_amount FROM budget
				WHERE budget_id = ? AND user_id = ?
				FOR SHARE
				""";
		List<BudgetContext> rows = jdbcTemplate.query(
				sql,
				(rs, rowNum) -> new BudgetContext(
						userId,
						budgetId,
						YearMonth.from(rs.getObject("month", LocalDate.class)),
						rs.getBigDecimal("total_amount")),
				budgetId,
				userId);
		if (rows.isEmpty()) {
			throw new ResourceNotFoundException("Бюджет не найден");
		}
		return rows.getFirst();
	}
}
