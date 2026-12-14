package com.rebalance.service.budget;

import com.rebalance.dto.request.budget.CreateCategoryRequest;
import com.rebalance.dto.request.budget.UpdateCategoryRequest;
import com.rebalance.dto.response.budget.CategoryResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CategoryService {
	public CategoryResponse createCategory(Long budgetId, CreateCategoryRequest request) {
		throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Создание категории пока не реализовано");
	}

	public CategoryResponse updateCategory(Long budgetId, Long categoryId, UpdateCategoryRequest request) {
		throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Изменение категории пока не реализовано");
	}

	public void deleteCategory(Long budgetId, Long categoryId) {
		throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Удаление категории пока не реализовано");
	}
}
