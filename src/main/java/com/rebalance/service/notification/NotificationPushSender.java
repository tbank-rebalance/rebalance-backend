package com.rebalance.service.notification;

import com.rebalance.dto.response.notification.NotificationResponse;

/**
 * Контракт адаптера push. Успех означает, что сервис доставки принял уведомление.
 * При ошибке адаптер сообщает об этом исключением.
 */
public interface NotificationPushSender {

	void send(int userId, NotificationResponse notification);
}
