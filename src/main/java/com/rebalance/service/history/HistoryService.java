package com.rebalance.service.history;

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

	/** Читает одну страницу без отдельного запроса общего количества записей. */
	@Transactional(readOnly = true)
	public HistoryPageResponse findHistory(int userId, int page, int size) {
		List<HistoryResponse> rows = repository.findByUserId(userId, (long) page * size, size + 1);
		boolean hasNext = rows.size() > size;
		List<HistoryResponse> items = List.copyOf(rows.subList(0, Math.min(size, rows.size())));
		String message = null;
		if (items.isEmpty()) {
			message = page == 0 ? "История изменений пока пуста" : "На этой странице нет записей";
		}
		return new HistoryPageResponse(items, page, size, hasNext, message);
	}
}
