package com.rebalance.dto.response.history;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import tools.jackson.databind.JsonNode;

/** Сохраненное изменение финансовых данных. */
public record HistoryResponse(
		int historyId,
		EntityType entityType,
		int entityId,
		Action action,

		@Schema(type = "object", description = "Значения до изменения; null при создании")
		JsonNode oldValues,

		@Schema(type = "object", description = "Значения после изменения; null при удалении")
		JsonNode newValues,

		@Schema(description = "Время изменения в UTC") LocalDateTime createdAt) {

	/** Типы сущностей из существующей таблицы change_history. */
	public enum EntityType {
		BUDGET,
		CATEGORY,
		TRANSACTION,
		GOAL,
		GOAL_CONTRIBUTION
	}

	/** Виды финансовых событий. */
	public enum Action {
		CREATE,
		UPDATE,
		DELETE,
		IMPORT,
		CONTRIBUTION
	}
}
