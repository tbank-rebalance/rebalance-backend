package com.rebalance.dto.response.notification;

import java.util.List;

/** Страница центра уведомлений от новых к старым. */
public record NotificationPageResponse(List<NotificationResponse> items, int page, int size, boolean hasNext) {}
