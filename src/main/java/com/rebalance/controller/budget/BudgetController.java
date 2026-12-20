package com.rebalance.controller.budget;

import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.response.budget.BudgetResponse;
import com.rebalance.service.budget.BudgetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/budgets")
@Tag(name = "Budgets", description = "Управление бюджетами")
public class BudgetController {
	private final BudgetService budgetService;

	public BudgetController(BudgetService budgetService) {
		this.budgetService = budgetService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Создать бюджет")
	@ApiResponses({
		@ApiResponse(responseCode = "201", description = "Бюджет создан"),
		@ApiResponse(responseCode = "400", description = "Некорректные данные"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "409", description = "Бюджет на этот месяц уже существует")
	})
	public BudgetResponse createBudget(@Valid @RequestBody CreateBudgetRequest request) {
		return budgetService.createBudget(request);
	}

	@GetMapping("/{budgetId}")
	@Operation(summary = "Получить бюджет")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Бюджет получен"),
		@ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет не найден")
	})
	public BudgetResponse getBudget(@PathVariable Long budgetId) {
		return budgetService.getBudget(budgetId);
	}

	@PutMapping("/{budgetId}")
	@Operation(summary = "Изменить бюджет")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Бюджет изменен"),
		@ApiResponse(responseCode = "400", description = "Некорректные данные"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет не найден")
	})
	public BudgetResponse updateBudget(@PathVariable Long budgetId, @Valid @RequestBody UpdateBudgetRequest request) {
		return budgetService.updateBudget(budgetId, request);
	}
}
