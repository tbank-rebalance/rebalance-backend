package com.rebalance.service.notification;

import com.rebalance.dto.response.notification.NotificationResponse;

/** Событие новой записи; публикуется внутри транзакции сохранения. */
public record NotificationCreated(int userId, NotificationResponse notification) {}
