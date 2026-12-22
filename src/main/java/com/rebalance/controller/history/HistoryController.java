package com.rebalance.controller.history;

import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.controller.CurrentUser;
import com.rebalance.dto.response.history.HistoryPageResponse;
import com.rebalance.service.history.HistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.security.Principal;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
				description = "Некорректные параметры страницы",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован", content = @Content)
	})
	public HistoryPageResponse getHistory(
			Principal principal,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return service.findHistory(CurrentUser.requireId(principal, UnauthorizedException::new), page, size);
	}
}
