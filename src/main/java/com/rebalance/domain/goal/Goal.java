package com.rebalance.domain.goal;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Сохранённые параметры цели без вычисляемых показателей. */
public record Goal(int goalId, String title, BigDecimal targetAmount, BigDecimal currentAmount, LocalDate deadline) {}
