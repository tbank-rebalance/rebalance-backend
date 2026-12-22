package com.rebalance.dto.response.history;

import java.util.List;

/** Страница истории с курсором следующей страницы, если она существует. */
public record HistoryPageResponse(
		List<HistoryResponse> items, int size, boolean hasNext, HistoryCursor nextCursor, String message) {}
