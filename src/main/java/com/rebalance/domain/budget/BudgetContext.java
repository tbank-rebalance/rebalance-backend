package com.rebalance.domain.budget;

import java.math.BigDecimal;
import java.time.YearMonth;

/** Данные бюджета, полученные при проверке владельца и установке блокировки. */
public record BudgetContext(int userId, int budgetId, YearMonth month, BigDecimal totalAmount) {}
