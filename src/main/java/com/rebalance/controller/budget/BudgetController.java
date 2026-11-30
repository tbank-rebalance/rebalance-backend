package com.rebalance.controller.budget;

import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.response.budget.BudgetResponse;
import com.rebalance.service.budget.BudgetService;
import io.swagger.v3.oas.annotations.Operation;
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
	public BudgetResponse createBudget(@Valid @RequestBody CreateBudgetRequest request) {
		return budgetService.createBudget(request);
	}

	@GetMapping("/{budgetId}")
	@Operation(summary = "Получить бюджет")
	public BudgetResponse getBudget(@PathVariable Long budgetId) {
		return budgetService.getBudget(budgetId);
	}

	@PutMapping("/{budgetId}")
	@Operation(summary = "Изменить бюджет")
	public BudgetResponse updateBudget(@PathVariable Long budgetId, @Valid @RequestBody UpdateBudgetRequest request) {
		return budgetService.updateBudget(budgetId, request);
	}
}
