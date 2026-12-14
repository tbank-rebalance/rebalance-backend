package com.rebalance.service.category;

import com.rebalance.common.exception.ConflictException;
import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.dto.request.category.CreateCategoryRequest;
import com.rebalance.dto.request.category.UpdateCategoryLimitsRequest;
import com.rebalance.dto.request.category.UpdateCategoryRequest;
import com.rebalance.dto.response.category.CategoryResponse;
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
import org.springframework.jdbc.core.JdbcTemplate;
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
	private final JdbcTemplate jdbcTemplate;
	private final Validator validator;

	public CategoryService(CategoryRepository categoryRepository, JdbcTemplate jdbcTemplate, Validator validator) {
		this.categoryRepository = categoryRepository;
		this.jdbcTemplate = jdbcTemplate;
		this.validator = validator;
	}

	/** Создание категории. */
	public CategoryResponse createCategory(Integer userId, Integer budgetId, CreateCategoryRequest request) {

		BigDecimal budgetAmount = getBudgetAmount(userId, budgetId);
		validateRequest(request);

		String name = request.name().strip();

		if (categoryRepository.existsByBudgetIdAndNameIgnoreCase(budgetId, name)) {
			throw new ConflictException("Категория уже существует");
		}

		Category category = new Category(
				budgetId,
				name,
				request.limitType().getId(),
				request.limitValue().setScale(2));

		List<Category> categories = new ArrayList<>(categoryRepository.findAllByBudgetId(budgetId));

		categories.add(category);

		validateLimits(categories, budgetAmount);

		return CategoryResponse.from(categoryRepository.saveAndFlush(category), budgetAmount);
	}

	/** Получение всех категорий бюджета. */
	public List<CategoryResponse> getCategories(Integer userId, Integer budgetId) {

		BigDecimal budgetAmount = getBudgetAmount(userId, budgetId);

		return categoryRepository.findAllByBudgetId(budgetId).stream()
				.map(category -> CategoryResponse.from(category, budgetAmount))
				.toList();
	}

	/** Получение конкретной категории. */
	public CategoryResponse getCategory(Integer userId, Integer budgetId, Integer categoryId) {

		BigDecimal budgetAmount = getBudgetAmount(userId, budgetId);

		return CategoryResponse.from(findCategory(budgetId, categoryId), budgetAmount);
	}

	/** Изменение категории. */
	public CategoryResponse updateCategory(
			Integer userId, Integer budgetId, Integer categoryId, UpdateCategoryRequest request) {

		BigDecimal budgetAmount = getBudgetAmount(userId, budgetId);
		Category category = findCategory(budgetId, categoryId);

		validateRequest(request);

		String name = request.name().strip();

		if (categoryRepository.existsByBudgetIdAndNameIgnoreCaseAndIdNot(budgetId, name, categoryId)) {
			throw new ConflictException("Категория уже существует");
		}

		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);

		category.update(name, category.getLimitTypeId(), request.limitValue().setScale(2));

		validateLimits(categories, budgetAmount);

		return CategoryResponse.from(categoryRepository.saveAndFlush(category), budgetAmount);
	}

	/** Удаление категории. */
	public void deleteCategory(Integer userId, Integer budgetId, Integer categoryId) {

		BigDecimal budgetAmount = getBudgetAmount(userId, budgetId);
		Category category = findCategory(budgetId, categoryId);

		List<Category> categories = new ArrayList<>(categoryRepository.findAllByBudgetId(budgetId));

		categories.removeIf(item -> item.getId().equals(categoryId));

		validateLimits(categories, budgetAmount);

		categoryRepository.delete(category);
	}

	/** Перераспределение лимитов всех категорий бюджета. */
	public List<CategoryResponse> updateLimits(Integer userId, Integer budgetId, UpdateCategoryLimitsRequest request) {

		BigDecimal budgetAmount = getBudgetAmount(userId, budgetId);
		validateRequest(request);

		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);

		applyLimits(categories, request.limitType(), request.limits());

		validateLimits(categories, budgetAmount);

		return categoryRepository.saveAllAndFlush(categories).stream()
				.map(category -> CategoryResponse.from(category, budgetAmount))
				.toList();
	}

	/** Создание категории с перераспределением процентов. */
	public CategoryResponse createPercentCategory(
			Integer userId, Integer budgetId, CreateCategoryRequest request, Map<Integer, BigDecimal> limits) {

		BigDecimal budgetAmount = getBudgetAmount(userId, budgetId);
		validateRequest(request);

		if (request.limitType() != LimitType.PERCENT) {
			throw badRequest("Требуется процентный тип лимита");
		}

		String name = request.name().strip();

		if (categoryRepository.existsByBudgetIdAndNameIgnoreCase(budgetId, name)) {
			throw new ConflictException("Категория уже существует");
		}

		List<Category> categories = new ArrayList<>(categoryRepository.findAllByBudgetId(budgetId));

		applyLimits(categories, LimitType.PERCENT, limits);

		Category category = new Category(
				budgetId, name, LimitType.PERCENT.getId(), request.limitValue().setScale(2));

		categories.add(category);

		validateLimits(categories, budgetAmount);

		categoryRepository.saveAllAndFlush(categories);

		return CategoryResponse.from(category, budgetAmount);
	}

	/** Удаление категории с перераспределением процентов. */
	public void deletePercentCategory(
			Integer userId, Integer budgetId, Integer categoryId, Map<Integer, BigDecimal> limits) {

		BigDecimal budgetAmount = getBudgetAmount(userId, budgetId);
		Category category = findCategory(budgetId, categoryId);

		if (category.getLimitTypeId() != LimitType.PERCENT.getId()) {
			throw badRequest("Требуется процентный тип лимита");
		}

		List<Category> categories = new ArrayList<>(categoryRepository.findAllByBudgetId(budgetId));

		categories.removeIf(item -> item.getId().equals(categoryId));

		applyLimits(categories, LimitType.PERCENT, limits);

		validateLimits(categories, budgetAmount);

		categoryRepository.delete(category);
		categoryRepository.saveAllAndFlush(categories);
	}

	/** Проверка возможности изменения общей суммы бюджета. */
	public void validateBudgetAmount(Integer budgetId, BigDecimal newAmount) {

		BigDecimal totalLimits = categoryRepository.sumLimits(budgetId, LimitType.AMOUNT.getId());

		if (totalLimits.compareTo(newAmount) > 0) {
			throw badRequest("Сумма бюджета меньше суммы денежных лимитов");
		}
	}

	/** Поиск категории внутри бюджета. */
	private Category findCategory(Integer budgetId, Integer categoryId) {

		return categoryRepository
				.findByIdAndBudgetId(categoryId, budgetId)
				.orElseThrow(() -> new ResourceNotFoundException("Категория не найдена"));
	}

	/** Проверка владельца и блокировка бюджета. */
	private BigDecimal getBudgetAmount(Integer userId, Integer budgetId) {

		if (userId == null || userId <= 0) {
			throw new UnauthorizedException();
		}

		List<BigDecimal> amounts =
				jdbcTemplate.query("""
				SELECT total_amount
				FROM budget
				WHERE budget_id = ? AND user_id = ?
				FOR UPDATE
				""", (rs, rowNum) -> rs.getBigDecimal("total_amount"), budgetId, userId);

		if (amounts.isEmpty()) {
			throw new ResourceNotFoundException("Бюджет не найден");
		}

		return amounts.getFirst();
	}

	/** Проверка входных данных. */
	private void validateRequest(Object request) {

		if (request == null || !validator.validate(request).isEmpty()) {
			throw badRequest("Некорректные данные категории");
		}
	}

	/** Установка новых лимитов категорий. */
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

			category.update(category.getName(), type.getId(), value.setScale(2));
		}
	}

	/** Проверка распределения лимитов. */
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

	/** Формирование ошибки 400. */
	private ResponseStatusException badRequest(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
