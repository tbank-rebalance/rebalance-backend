package com.rebalance.service.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.rebalance.dto.response.history.HistoryResponse;
import com.rebalance.repository.history.HistoryRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class HistoryServiceTest {

	private final HistoryRepository repository = mock(HistoryRepository.class);
	private final HistoryService service = new HistoryService(repository);

	/** Для определения следующей страницы достаточно одной дополнительной строки. */
	@Test
	void readsOneExtraRowWithoutCountingAllHistory() {
		HistoryResponse first = entry(3);
		HistoryResponse second = entry(2);
		HistoryResponse extra = entry(1);
		when(repository.findByUserId(42, 0L, 3)).thenReturn(List.of(first, second, extra));

		var page = service.findHistory(42, 0, 2);

		assertThat(page.items()).containsExactly(first, second);
		assertThat(page.hasNext()).isTrue();
		assertThat(page.message()).isNull();
		verify(repository).findByUserId(42, 0L, 3);
		verifyNoMoreInteractions(repository);
	}

	/** Смещение вычисляется в long, в том числе для очень большого номера страницы. */
	@Test
	void handlesLargeOffsetWithoutIntegerOverflow() {
		when(repository.findByUserId(42, (long) Integer.MAX_VALUE * 100, 101)).thenReturn(List.of());

		var page = service.findHistory(42, Integer.MAX_VALUE, 100);

		assertThat(page.items()).isEmpty();
		assertThat(page.hasNext()).isFalse();
		assertThat(page.message()).isEqualTo("На этой странице нет записей");
		verify(repository).findByUserId(42, (long) Integer.MAX_VALUE * 100, 101);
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
