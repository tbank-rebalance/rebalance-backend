package com.rebalance.controller.budget;

import java.security.Principal;
import java.time.YearMonth;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.controller.CurrentUser;
import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.response.budget.BudgetResponse;
import com.rebalance.service.budget.BudgetService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;

/** HTTP API месячных бюджетов текущего пользователя. */
@RestController
@RequestMapping("/api/budgets")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Бюджеты", description = "Управление бюджетами")
public class BudgetController {
	private final BudgetService budgetService;

	/** Подключает сервис бюджетов. */
	public BudgetController(BudgetService budgetService) {
		this.budgetService = budgetService;
	}

	/** Создает бюджет для владельца JWT. */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Создать бюджет")
	@ApiResponses({
		@ApiResponse(responseCode = "201", description = "Бюджет создан"),
		@ApiResponse(
				responseCode = "400",
				description = "Некорректные данные",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован", content = @Content),
		@ApiResponse(
				responseCode = "409",
				description = "Бюджет на этот месяц уже существует",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
	})
	public BudgetResponse createBudget(Principal principal, @Valid @RequestBody CreateBudgetRequest request) {
		return budgetService.createBudget(currentUserId(principal), request);
	}

	/** Возвращает бюджет вместе с расходами и лимитами. */
	@GetMapping("/{budgetId}")
	@Operation(summary = "Получить бюджет")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Бюджет получен"),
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
	public BudgetResponse getBudget(Principal principal, @PathVariable @Positive Integer budgetId) {
		return budgetService.getBudgetById(currentUserId(principal), budgetId);
	}

	/** Находит бюджет за выбранный месяц. */
	@GetMapping
	@Operation(summary = "Получить бюджет за месяц")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Бюджет получен"),
		@ApiResponse(
				responseCode = "400",
				description = "Укажите месяц в формате YYYY-MM",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован", content = @Content),
		@ApiResponse(
				responseCode = "404",
				description = "Бюджет не найден",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
	})
	public BudgetResponse getBudgetByMonth(
			Principal principal,
			@RequestParam
					@DateTimeFormat(pattern = "uuuu-MM")
					@Parameter(schema = @Schema(type = "string", example = "2026-12"))
					YearMonth month) {
		return budgetService.getBudgetByMonth(currentUserId(principal), month);
	}

	/** Изменяет сумму при совпадении версии и соблюдении денежных лимитов. */
	@PutMapping("/{budgetId}")
	@Operation(summary = "Изменить бюджет")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Бюджет изменен"),
		@ApiResponse(
				responseCode = "400",
				description = "Некорректные данные или сумма меньше денежных лимитов",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован", content = @Content),
		@ApiResponse(
				responseCode = "404",
				description = "Бюджет не найден",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
		@ApiResponse(
				responseCode = "409",
				description = "Версия устарела. Получите бюджет повторно",
				content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
	})
	public BudgetResponse updateBudget(
			Principal principal,
			@PathVariable @Positive Integer budgetId,
			@Valid @RequestBody UpdateBudgetRequest request) {
		return budgetService.updateBudget(currentUserId(principal), budgetId, request);
	}

	/** Читает идентификатор из проверенного контекста Spring Security. */
	private static int currentUserId(Principal principal) {
		return CurrentUser.requireId(principal, UnauthorizedException::new);
	}
}
