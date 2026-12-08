package com.rebalance.dto.response.transaction;

import java.util.List;

/**
 * Страница операций, отсортированных от новых к старым.
 *
 * @param items операции на странице
 * @param page номер страницы, начиная с нуля
 * @param size запрошенный размер страницы
 * @param hasNext есть ли следующая страница
 */
public record TransactionPageResponse(List<TransactionResponse> items, int page, int size, boolean hasNext) {}
