package com.rebalance.service.notification;

import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.domain.notification.LimitThresholds;
import com.rebalance.dto.response.notification.NotificationPageResponse;
import com.rebalance.dto.response.notification.NotificationResponse;
import com.rebalance.repository.notification.NotificationRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Формирует уведомления из рассчитанных рублевых расходов и лимитов. */
@Service
public class NotificationService {

	private final NotificationRepository repository;
	private final ApplicationEventPublisher events;

	public NotificationService(NotificationRepository repository, ApplicationEventPublisher events) {
		this.repository = repository;
		this.events = events;
	}

	/**
	 * Принимает актуальные суммы из сервиса расходов после их изменения.
	 * Вызывающая операция должна предоставить согласованные суммы с учетом блокировки бюджета.
	 * Повторная проверка не создает дублей и не публикует повторных событий.
	 */
	@Transactional
	public int checkCategoryLimit(
			int userId, int budgetId, int categoryId, BigDecimal spentAmount, BigDecimal limitAmount) {
		if (userId <= 0 || budgetId <= 0 || categoryId <= 0) {
			throw new IllegalArgumentException("Некорректный идентификатор");
		}
		int created = 0;
		for (int threshold : LimitThresholds.reached(spentAmount, limitAmount)) {
			var notification = repository.insertIfAbsent(userId, budgetId, categoryId, threshold);
			if (notification.isPresent()) {
				events.publishEvent(new NotificationCreated(userId, notification.get()));
				created++;
			}
		}
		return created;
	}

	@Transactional(readOnly = true)
	public NotificationPageResponse findNotifications(int userId, int page, int size) {
		List<NotificationResponse> rows = repository.findByUserId(userId, (long) page * size, size + 1);
		return new NotificationPageResponse(
				List.copyOf(rows.subList(0, Math.min(size, rows.size()))), page, size, rows.size() > size);
	}

	@Transactional
	public NotificationResponse markRead(int userId, int notificationId) {
		return repository
				.markRead(userId, notificationId)
				.orElseThrow(() -> new ResourceNotFoundException("Уведомление не найдено"));
	}
}
