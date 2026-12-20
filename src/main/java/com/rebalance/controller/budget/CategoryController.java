package com.rebalance.controller.budget;

import com.rebalance.dto.request.budget.CreateCategoryRequest;
import com.rebalance.dto.request.budget.UpdateCategoryRequest;
import com.rebalance.dto.response.budget.CategoryResponse;
import com.rebalance.service.budget.CategoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/budgets/{budgetId}/categories")
@Tag(name = "Categories", description = "Управление категориями расходов")
public class CategoryController {
	private final CategoryService categoryService;

	public CategoryController(CategoryService categoryService) {
		this.categoryService = categoryService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Создать категорию расходов")
	@ApiResponses({
		@ApiResponse(responseCode = "201", description = "Категория создана"),
		@ApiResponse(responseCode = "400", description = "Некорректные данные"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет не найден"),
		@ApiResponse(responseCode = "409", description = "Категория с таким названием уже существует")
	})
	public CategoryResponse createCategory(
			@PathVariable Long budgetId, @Valid @RequestBody CreateCategoryRequest request) {
		return categoryService.createCategory(budgetId, request);
	}

	@PutMapping("/{categoryId}")
	@Operation(summary = "Изменить категорию расходов")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Категория изменена"),
		@ApiResponse(responseCode = "400", description = "Некорректные данные"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет или категория не найдены"),
		@ApiResponse(responseCode = "409", description = "Категория с таким названием уже существует")
	})
	public CategoryResponse updateCategory(
			@PathVariable Long budgetId,
			@PathVariable Long categoryId,
			@Valid @RequestBody UpdateCategoryRequest request) {
		return categoryService.updateCategory(budgetId, categoryId, request);
	}

	@DeleteMapping("/{categoryId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Удалить категорию расходов")
	@ApiResponses({
		@ApiResponse(responseCode = "204", description = "Категория удалена"),
		@ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет или категория не найдены")
	})
	public void deleteCategory(@PathVariable Long budgetId, @PathVariable Long categoryId) {
		categoryService.deleteCategory(budgetId, categoryId);
	}
}
