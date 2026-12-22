package com.rebalance.dto.response.history;

import java.util.List;

/** Страница истории; сообщение заполняется при отсутствии записей на странице. */
public record HistoryPageResponse(List<HistoryResponse> items, int page, int size, boolean hasNext, String message) {}
