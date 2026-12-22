package com.rebalance.service.history;

import com.rebalance.dto.response.history.HistoryCursor;
import com.rebalance.dto.response.history.HistoryPageResponse;
import com.rebalance.dto.response.history.HistoryResponse;
import com.rebalance.repository.history.HistoryRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Предоставляет историю финансовых изменений текущего пользователя. */
@Service
public class HistoryService {

	private final HistoryRepository repository;

	public HistoryService(HistoryRepository repository) {
		this.repository = repository;
	}

	/** Читает записи строго после курсора без отдельного запроса общего количества. */
	@Transactional(readOnly = true)
	public HistoryPageResponse findHistory(int userId, HistoryCursor cursor, int size) {
		List<HistoryResponse> rows = repository.findByUserId(userId, cursor, size + 1);
		boolean hasNext = rows.size() > size;
		List<HistoryResponse> items = List.copyOf(rows.subList(0, Math.min(size, rows.size())));
		HistoryCursor nextCursor = null;
		if (hasNext) {
			HistoryResponse last = items.getLast();
			nextCursor = new HistoryCursor(last.createdAt(), last.historyId());
		}
		String message = null;
		if (items.isEmpty()) {
			message = cursor == null ? "История изменений пока пуста" : "На этой странице нет записей";
		}
		return new HistoryPageResponse(items, size, hasNext, nextCursor, message);
	}
}
