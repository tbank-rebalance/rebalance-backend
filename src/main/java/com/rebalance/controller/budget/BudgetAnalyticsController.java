package com.rebalance.controller.budget;

import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.controller.CurrentUser;
import com.rebalance.dto.response.budget.BudgetAnalyticsResponse;
import com.rebalance.service.budget.BudgetAnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import java.security.Principal;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** HTTP API аналитики месячного бюджета. */
@RestController
@RequestMapping("/api/budgets")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Budgets", description = "Управление бюджетами")
public class BudgetAnalyticsController {
	private final BudgetAnalyticsService analyticsService;

	public BudgetAnalyticsController(BudgetAnalyticsService analyticsService) {
		this.analyticsService = analyticsService;
	}

	@GetMapping("/{budgetId}/analytics")
	@Operation(summary = "Получить аналитику бюджета")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Аналитика бюджета"),
		@ApiResponse(
				responseCode = "400",
				description = "Некорректный идентификатор",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован", content = @Content),
		@ApiResponse(
				responseCode = "404",
				description = "Бюджет не найден",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
	})
	public BudgetAnalyticsResponse getAnalytics(Principal principal, @PathVariable @Positive Integer budgetId) {
		return analyticsService.getAnalytics(CurrentUser.requireId(principal, UnauthorizedException::new), budgetId);
	}
}
