package com.rebalance.dto.response.history;

import java.time.LocalDateTime;

/** Позиция последней записи на полученной странице. Время указано в UTC. */
public record HistoryCursor(LocalDateTime createdAt, int historyId) {}
