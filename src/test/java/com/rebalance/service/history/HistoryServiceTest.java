package com.rebalance.service.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.rebalance.dto.response.history.HistoryCursor;
import com.rebalance.dto.response.history.HistoryResponse;
import com.rebalance.repository.history.HistoryRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class HistoryServiceTest {

	private final HistoryRepository repository = mock(HistoryRepository.class);
	private final HistoryService service = new HistoryService(repository);

	/** Курсор указывает на последнюю возвращенную запись, а не на дополнительную строку. */
	@Test
	void readsOneExtraRowAndReturnsLastItemAsCursor() {
		HistoryResponse first = entry(3);
		HistoryResponse second = entry(2);
		HistoryResponse extra = entry(1);
		when(repository.findByUserId(42, null, 3)).thenReturn(List.of(first, second, extra));

		var page = service.findHistory(42, null, 2);

		assertThat(page.items()).containsExactly(first, second);
		assertThat(page.hasNext()).isTrue();
		assertThat(page.nextCursor()).isEqualTo(new HistoryCursor(second.createdAt(), second.historyId()));
		assertThat(page.message()).isNull();
		verify(repository).findByUserId(42, null, 3);
		verifyNoMoreInteractions(repository);
	}

	/** Конечная страница не содержит курсора для продолжения. */
	@Test
	void returnsNoCursorOnLastPage() {
		HistoryResponse last = entry(1);
		var cursor = new HistoryCursor(last.createdAt(), 2);
		when(repository.findByUserId(42, cursor, 3)).thenReturn(List.of(last));

		var page = service.findHistory(42, cursor, 2);

		assertThat(page.items()).containsExactly(last);
		assertThat(page.hasNext()).isFalse();
		assertThat(page.nextCursor()).isNull();
		assertThat(page.message()).isNull();
		verify(repository).findByUserId(42, cursor, 3);
		verifyNoMoreInteractions(repository);
	}

	@Test
	void returnsMessageWhenCursorHasNoOlderEntries() {
		var cursor = new HistoryCursor(entry(1).createdAt(), 1);
		when(repository.findByUserId(42, cursor, 3)).thenReturn(List.of());

		var page = service.findHistory(42, cursor, 2);

		assertThat(page.items()).isEmpty();
		assertThat(page.hasNext()).isFalse();
		assertThat(page.nextCursor()).isNull();
		assertThat(page.message()).isEqualTo("На этой странице нет записей");
	}

	private static HistoryResponse entry(int id) {
		return new HistoryResponse(
				id,
				HistoryResponse.EntityType.BUDGET,
				10,
				HistoryResponse.Action.UPDATE,
				null,
				null,
				LocalDateTime.of(2026, 12, 1, 0, 0));
	}
}
