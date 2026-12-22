package com.rebalance.service.notification;

import com.rebalance.repository.notification.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/** Отправляет push только после фиксации записи в центре уведомлений. */
@Component
public class NotificationPushDelivery {

	private static final Logger LOGGER = LoggerFactory.getLogger(NotificationPushDelivery.class);

	private final ObjectProvider<NotificationPushSender> senderProvider;
	private final NotificationRepository repository;
	private final TransactionTemplate transaction;

	public NotificationPushDelivery(
			ObjectProvider<NotificationPushSender> senderProvider,
			NotificationRepository repository,
			PlatformTransactionManager transactionManager) {
		this.senderProvider = senderProvider;
		this.repository = repository;
		this.transaction = new TransactionTemplate(transactionManager);
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void deliver(NotificationCreated event) {
		int notificationId = event.notification().notificationId();
		try {
			NotificationPushSender sender = senderProvider.getIfAvailable();
			if (sender == null) {
				return;
			}
			sender.send(event.userId(), event.notification());
		} catch (RuntimeException exception) {
			LOGGER.warn("Не удалось отправить push для уведомления {}", notificationId, exception);
			return;
		}

		try {
			transaction.executeWithoutResult(status -> repository.markPushSent(event.userId(), notificationId));
		} catch (RuntimeException exception) {
			LOGGER.warn("Push принят, но не удалось зафиксировать отправку уведомления {}", notificationId, exception);
		}
	}
}
