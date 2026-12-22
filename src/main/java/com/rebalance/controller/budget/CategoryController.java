package com.rebalance.controller.budget;

import java.security.Principal;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.dto.request.budget.CreateCategoryRequest;
import com.rebalance.dto.request.budget.UpdateCategoryLimitsRequest;
import com.rebalance.dto.request.budget.UpdateCategoryRequest;
import com.rebalance.dto.response.budget.CategoryResponse;
import com.rebalance.service.budget.CategoryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;

@RestController
@RequestMapping("/api/budgets/{budgetId}/categories")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Категории", description = "Управление категориями расходов")
public class CategoryController {

	private final CategoryService categoryService;

	public CategoryController(CategoryService categoryService) {
		this.categoryService = categoryService;
	}

	/** Создание категории */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Создать категорию расходов")
	@ApiResponses({
		@ApiResponse(responseCode = "201", description = "Категория создана"),
		@ApiResponse(responseCode = "400", description = "Некорректные данные или лимиты"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет не найден"),
		@ApiResponse(responseCode = "409", description = "Категория с таким названием уже существует")
	})
	public CategoryResponse createCategory(
			Principal principal,
			@PathVariable @Positive Integer budgetId,
			@Valid @RequestBody CreateCategoryRequest request) {

		return categoryService.createCategory(currentUserId(principal), budgetId, request);
	}

	/** Получение всех категорий бюджета */
	@GetMapping
	@Operation(summary = "Получить категории бюджета")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Список категорий получен"),
		@ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет не найден")
	})
	public List<CategoryResponse> getCategories(Principal principal, @PathVariable @Positive Integer budgetId) {

		return categoryService.getCategories(currentUserId(principal), budgetId);
	}

	/** Получение конкретной категории */
	@GetMapping("/{categoryId}")
	@Operation(summary = "Получить категорию расходов")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Категория получена"),
		@ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет или категория не найдены")
	})
	public CategoryResponse getCategory(
			Principal principal, @PathVariable @Positive Integer budgetId, @PathVariable @Positive Integer categoryId) {

		return categoryService.getCategory(currentUserId(principal), budgetId, categoryId);
	}

	/** Изменение категории */
	@PutMapping("/{categoryId}")
	@Operation(summary = "Изменить категорию расходов")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Категория изменена"),
		@ApiResponse(responseCode = "400", description = "Некорректные данные или лимиты"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет или категория не найдены"),
		@ApiResponse(responseCode = "409", description = "Категория с таким названием уже существует")
	})
	public CategoryResponse updateCategory(
			Principal principal,
			@PathVariable @Positive Integer budgetId,
			@PathVariable @Positive Integer categoryId,
			@Valid @RequestBody UpdateCategoryRequest request) {

		return categoryService.updateCategory(currentUserId(principal), budgetId, categoryId, request);
	}

	/** Удаление категории */
	@DeleteMapping("/{categoryId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Удалить категорию расходов")
	@ApiResponses({
		@ApiResponse(responseCode = "204", description = "Категория удалена"),
		@ApiResponse(responseCode = "400", description = "Некорректный идентификатор или распределение лимитов"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет или категория не найдены")
	})
	public void deleteCategory(
			Principal principal, @PathVariable @Positive Integer budgetId, @PathVariable @Positive Integer categoryId) {

		categoryService.deleteCategory(currentUserId(principal), budgetId, categoryId);
	}

	/** Перераспределение лимитов бюджета */
	@PutMapping("/limits")
	@Operation(summary = "Перераспределить лимиты категорий")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Лимиты изменены"),
		@ApiResponse(responseCode = "400", description = "Некорректное распределение лимитов"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет не найден")
	})
	public List<CategoryResponse> updateLimits(
			Principal principal,
			@PathVariable @Positive Integer budgetId,
			@Valid @RequestBody UpdateCategoryLimitsRequest request) {

		return categoryService.updateLimits(currentUserId(principal), budgetId, request);
	}

	/** Удаление категории с перераспределением процентных лимитов */
	@PostMapping("/{categoryId}/delete-with-redistribution")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Удалить категорию с перераспределением лимитов")
	@ApiResponses({
		@ApiResponse(responseCode = "204", description = "Категория удалена, лимиты перераспределены"),
		@ApiResponse(responseCode = "400", description = "Некорректное распределение лимитов"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Бюджет или категория не найдены")
	})
	public void deleteCategoryWithRedistribution(
			Principal principal,
			@PathVariable @Positive Integer budgetId,
			@PathVariable @Positive Integer categoryId,
			@Valid @RequestBody UpdateCategoryLimitsRequest request) {

		categoryService.deleteCategoryWithRedistribution(currentUserId(principal), budgetId, categoryId, request);
	}

	/** Получает идентификатор пользователя из контекста аутентификации */
	private static Integer currentUserId(Principal principal) {

		if (principal == null) {
			throw new UnauthorizedException();
		}

		try {
			int userId = Integer.parseInt(principal.getName());

			if (userId <= 0) {
				throw new UnauthorizedException();
			}

			return userId;

		} catch (NumberFormatException ex) {
			throw new UnauthorizedException();
		}
	}
}
