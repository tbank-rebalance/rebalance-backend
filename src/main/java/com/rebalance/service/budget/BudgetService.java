package com.rebalance.service.budget;

import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.response.budget.BudgetResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BudgetService {
	public BudgetResponse createBudget(CreateBudgetRequest request) {
		throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Создание бюджета пока не реализовано");
	}

	public BudgetResponse getBudget(Long budgetId) {
		throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Получение бюджета пока не реализовано");
	}

	public BudgetResponse updateBudget(Long budgetId, UpdateBudgetRequest request) {
		throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Изменение бюджета пока не реализовано");
	}
}
