package com.rebalance.dto.response.notification;

import java.time.LocalDateTime;

/** Уведомление о достижении лимита категории. */
public record NotificationResponse(
		int notificationId,
		int budgetId,
		int categoryId,
		int thresholdPercent,
		String message,
		boolean read,
		LocalDateTime createdAt,
		LocalDateTime pushSentAt) {}
