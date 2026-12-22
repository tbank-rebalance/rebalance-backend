package com.rebalance.service.budget;

import com.rebalance.common.exception.ConflictException;
import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.domain.budget.BudgetContext;
import com.rebalance.dto.request.budget.CreateCategoryRequest;
import com.rebalance.dto.request.budget.UpdateCategoryLimitsRequest;
import com.rebalance.dto.request.budget.UpdateCategoryRequest;
import com.rebalance.dto.response.budget.CategoryResponse;
import com.rebalance.entity.category.Category;
import com.rebalance.entity.category.LimitType;
import com.rebalance.repository.category.CategoryRepository;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Сервис управления категориями расходов. */
@Service
@Transactional
public class CategoryService {

	private static final BigDecimal MAX_PERCENT = new BigDecimal("100");
	private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

	private final CategoryRepository categoryRepository;
	private final Validator validator;
	private final BudgetAccessService budgetAccess;
	private final BudgetExpenseService expenses;
	private final BudgetChangeService changes;

	public CategoryService(
			CategoryRepository categoryRepository,
			Validator validator,
			BudgetAccessService budgetAccess,
			BudgetExpenseService expenses,
			BudgetChangeService changes) {
		this.categoryRepository = categoryRepository;
		this.validator = validator;
		this.budgetAccess = budgetAccess;
		this.expenses = expenses;
		this.changes = changes;
	}

	/** Создаёт категорию расходов. */
	public CategoryResponse createCategory(Integer userId, Integer budgetId, CreateCategoryRequest request) {

		BudgetContext budget = budgetAccess.lockForUpdate(userId, budgetId);
		validateRequest(request);

		String name = request.name().strip();
		LimitType type = LimitType.fromId(request.limitTypeId());

		if (categoryRepository.existsByBudgetIdAndNameIgnoreCase(budgetId, name)) {
			throw new ConflictException("Категория уже существует");
		}

		List<Category> categories = new ArrayList<>(categoryRepository.findAllByBudgetId(budgetId));

		// Перераспределение при создании процентной категории.
		if (request.limits() != null) {
			if (type != LimitType.PERCENT) {
				throw badRequest("Перераспределение допускается только для процентных лимитов");
			}

			ensurePercentCategories(categories);
			applyLimits(categories, type, request.limits());
		}

		Category category =
				new Category(budgetId, name, type.getId(), request.limitValue().setScale(2));

		categories.add(category);

		validateLimits(categories, budget.totalAmount());

		Category saved = categoryRepository.saveAndFlush(category);

		categories.set(categories.size() - 1, saved);

		return findResponse(changes.afterChange(budget, categories).categories(), saved.getId());
	}

	/** Возвращает все категории бюджета. */
	public List<CategoryResponse> getCategories(Integer userId, Integer budgetId) {

		BudgetContext budget = budgetAccess.lockForRead(userId, budgetId);

		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);

		return expenses.summarize(budget, categories).categories();
	}

	/** Возвращает конкретную категорию бюджета. */
	public CategoryResponse getCategory(Integer userId, Integer budgetId, Integer categoryId) {

		BudgetContext budget = budgetAccess.lockForRead(userId, budgetId);

		Category category = findCategory(budgetId, categoryId);

		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);

		return findResponse(expenses.summarize(budget, categories).categories(), category.getId());
	}

	/** Изменяет название и лимит категории. */
	public CategoryResponse updateCategory(
			Integer userId, Integer budgetId, Integer categoryId, UpdateCategoryRequest request) {

		BudgetContext budget = budgetAccess.lockForUpdate(userId, budgetId);

		Category category = findCategory(budgetId, categoryId);

		validateRequest(request);

		LimitType requestedType = LimitType.fromId(request.limitTypeId());

		// Обычное изменение категории не меняет тип лимита.
		if (category.getLimitTypeId() != requestedType.getId()) {
			throw badRequest("Тип лимита можно изменить только при перераспределении");
		}

		String name = request.name().strip();

		if (categoryRepository.existsByBudgetIdAndNameIgnoreCaseAndIdNot(budgetId, name, categoryId)) {
			throw new ConflictException("Категория уже существует");
		}

		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);

		category.update(name, request.limitValue().setScale(2));

		validateLimits(categories, budget.totalAmount());

		Category saved = categoryRepository.saveAndFlush(category);

		return findResponse(changes.afterChange(budget, categories).categories(), saved.getId());
	}

	/** Удаляет категорию. */
	public void deleteCategory(Integer userId, Integer budgetId, Integer categoryId) {

		BudgetContext budget = budgetAccess.lockForUpdate(userId, budgetId);

		Category category = findCategory(budgetId, categoryId);

		List<Category> categories = new ArrayList<>(categoryRepository.findAllByBudgetId(budgetId));

		categories.removeIf(item -> item.getId().equals(categoryId));

		validateLimits(categories, budget.totalAmount());

		categoryRepository.delete(category);
		categoryRepository.flush();
		changes.afterChange(budget, categories);
	}

	/** Перераспределяет лимиты всех категорий бюджета. */
	public List<CategoryResponse> updateLimits(Integer userId, Integer budgetId, UpdateCategoryLimitsRequest request) {

		BudgetContext budget = budgetAccess.lockForUpdate(userId, budgetId);

		validateRequest(request);

		LimitType type = LimitType.fromId(request.limitTypeId());

		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);

		applyLimits(categories, type, request.limits());

		validateLimits(categories, budget.totalAmount());

		List<Category> savedCategories = categoryRepository.saveAllAndFlush(categories);

		return changes.afterChange(budget, savedCategories).categories();
	}

	/** Удаляет процентную категорию с перераспределением лимитов. */
	public void deleteCategoryWithRedistribution(
			Integer userId, Integer budgetId, Integer categoryId, UpdateCategoryLimitsRequest request) {

		BudgetContext budget = budgetAccess.lockForUpdate(userId, budgetId);

		Category category = findCategory(budgetId, categoryId);

		validateRequest(request);

		LimitType type = LimitType.fromId(request.limitTypeId());

		if (type != LimitType.PERCENT || category.getLimitTypeId() != LimitType.PERCENT.getId()) {
			throw badRequest("Требуется процентный тип лимита");
		}

		List<Category> categories = new ArrayList<>(categoryRepository.findAllByBudgetId(budgetId));

		ensurePercentCategories(categories);

		categories.removeIf(item -> item.getId().equals(categoryId));

		applyLimits(categories, type, request.limits());

		validateLimits(categories, budget.totalAmount());

		categoryRepository.delete(category);

		List<Category> savedCategories = categoryRepository.saveAllAndFlush(categories);
		changes.afterChange(budget, savedCategories);
	}

	/** Находит категорию внутри указанного бюджета. */
	private Category findCategory(Integer budgetId, Integer categoryId) {

		if (categoryId == null || categoryId <= 0) {
			throw badRequest("Некорректный идентификатор категории");
		}

		return categoryRepository
				.findByIdAndBudgetId(categoryId, budgetId)
				.orElseThrow(() -> new ResourceNotFoundException("Категория не найдена"));
	}

	/** Проверяет входные данные. */
	private void validateRequest(Object request) {
		if (request == null || !validator.validate(request).isEmpty()) {
			throw badRequest("Некорректные данные категории");
		}
	}

	/** Запрещает неявную смену денежного типа лимитов. */
	private void ensurePercentCategories(List<Category> categories) {
		if (categories.stream().anyMatch(category -> category.getLimitTypeId() != LimitType.PERCENT.getId())) {

			throw badRequest("Бюджет содержит денежные лимиты");
		}
	}

	/** Устанавливает новые значения лимитов. */
	private void applyLimits(List<Category> categories, LimitType type, Map<Integer, BigDecimal> limits) {

		if (limits == null) {
			throw badRequest("Лимиты обязательны");
		}

		Set<Integer> ids = new HashSet<>();

		for (Category category : categories) {
			ids.add(category.getId());
		}

		if (!ids.equals(limits.keySet())) {
			throw badRequest("Необходимо указать лимиты всех категорий");
		}

		for (Category category : categories) {
			BigDecimal value = limits.get(category.getId());

			if (value == null || value.signum() < 0 || value.scale() > 2 || value.compareTo(MAX_AMOUNT) > 0) {

				throw badRequest("Некорректное значение лимита");
			}

			category.updateLimit(type.getId(), value.setScale(2));
		}
	}

	/** Проверяет общую сумму и тип лимитов. */
	private void validateLimits(List<Category> categories, BigDecimal budgetAmount) {

		if (categories.isEmpty()) {
			return;
		}

		int type = categories.getFirst().getLimitTypeId();

		BigDecimal sum = BigDecimal.ZERO;

		for (Category category : categories) {
			if (category.getLimitTypeId() != type) {
				throw badRequest("Нельзя смешивать типы лимитов");
			}

			if (type == LimitType.PERCENT.getId() && category.getLimitValue().compareTo(MAX_PERCENT) > 0) {

				throw badRequest("Процентный лимит не может превышать 100%");
			}

			sum = sum.add(category.getLimitValue());
		}

		if (type == LimitType.PERCENT.getId() && sum.compareTo(MAX_PERCENT) != 0) {

			throw badRequest("Сумма процентных лимитов должна составлять 100%");
		}

		if (type == LimitType.AMOUNT.getId() && sum.compareTo(budgetAmount) > 0) {

			throw badRequest("Сумма лимитов превышает бюджет");
		}
	}

	private CategoryResponse findResponse(List<CategoryResponse> responses, Integer categoryId) {
		return responses.stream()
				.filter(response -> response.categoryId().equals(categoryId.longValue()))
				.findFirst()
				.orElseThrow(() -> new ResourceNotFoundException("Категория не найдена"));
	}

	/** Формирует ошибку 400. */
	private ResponseStatusException badRequest(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
