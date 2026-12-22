package com.rebalance.controller.history;

import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.controller.CurrentUser;
import com.rebalance.dto.response.history.HistoryCursor;
import com.rebalance.dto.response.history.HistoryPageResponse;
import com.rebalance.service.history.HistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.security.Principal;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** HTTP API истории изменений авторизованного пользователя. */
@RestController
@RequestMapping("/api/history")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "История изменений", description = "История финансовых данных")
public class HistoryController {

	private final HistoryService service;

	public HistoryController(HistoryService service) {
		this.service = service;
	}

	@GetMapping
	@Operation(summary = "Получить историю изменений текущего пользователя")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Страница истории изменений"),
		@ApiResponse(
				responseCode = "400",
				description = "Некорректный курсор или размер страницы",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован", content = @Content)
	})
	public HistoryPageResponse getHistory(
			Principal principal,
			@RequestParam(name = "beforeCreatedAt", required = false)
					@Parameter(
							description = "Время из nextCursor в UTC, без смещения",
							example = "2026-12-22T12:00:00.123456")
					String beforeCreatedAt,
			@RequestParam(name = "beforeHistoryId", required = false) @Positive Integer beforeHistoryId,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		int userId = CurrentUser.requireId(principal, UnauthorizedException::new);
		return service.findHistory(userId, parseCursor(beforeCreatedAt, beforeHistoryId), size);
	}

	/** Курсор передается целиком; время соответствует точности PostgreSQL в микросекундах. */
	private static HistoryCursor parseCursor(String beforeCreatedAt, Integer beforeHistoryId) {
		if (beforeCreatedAt == null && beforeHistoryId == null) {
			return null;
		}
		if (beforeCreatedAt == null || beforeHistoryId == null) {
			throw invalidCursor();
		}
		LocalDateTime createdAt;
		try {
			createdAt = LocalDateTime.parse(beforeCreatedAt);
		} catch (DateTimeParseException exception) {
			throw invalidCursor();
		}
		if (createdAt.getYear() < 1 || createdAt.getYear() > 9999 || createdAt.getNano() % 1000 != 0) {
			throw invalidCursor();
		}
		return new HistoryCursor(createdAt, beforeHistoryId);
	}

	private static ResponseStatusException invalidCursor() {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный курсор истории");
	}
}
