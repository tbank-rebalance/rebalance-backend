package com.rebalance.service.budget;

import com.rebalance.common.exception.ConflictException;
import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.domain.transaction.TransactionDates;
import com.rebalance.dto.request.budget.CreateCategoryRequest;
import com.rebalance.dto.request.budget.UpdateCategoryLimitsRequest;
import com.rebalance.dto.request.budget.UpdateCategoryRequest;
import com.rebalance.dto.response.budget.CategoryResponse;
import com.rebalance.entity.category.Category;
import com.rebalance.entity.category.LimitType;
import com.rebalance.repository.category.CategoryRepository;
import com.rebalance.service.notification.NotificationService;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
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
	private static final BigDecimal ONE_KOPECK = new BigDecimal("0.01");

	private final CategoryRepository categoryRepository;
	private final JdbcTemplate jdbcTemplate;
	private final Validator validator;
	private final ZoneId operationsZone;
	private final NotificationService notificationService;

	/** Создаёт сервис управления категориями. */
	public CategoryService(
			CategoryRepository categoryRepository,
			JdbcTemplate jdbcTemplate,
			Validator validator,
			NotificationService notificationService,
			@Value("${transactions.time-zone}") ZoneId operationsZone) {

		this.categoryRepository = categoryRepository;
		this.jdbcTemplate = jdbcTemplate;
		this.validator = validator;
		this.operationsZone = operationsZone;
		this.notificationService = notificationService;
	}

	/** Создаёт категорию расходов. */
	public CategoryResponse createCategory(Integer userId, Integer budgetId, CreateCategoryRequest request) {

		BigDecimal budgetAmount = lockBudget(userId, budgetId);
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

		validateLimits(categories, budgetAmount);

		Category saved = categoryRepository.saveAndFlush(category);

		categories.set(categories.size() - 1, saved);

		return responseAfterChange(userId, budgetId, categories, budgetAmount, saved);
	}

	/** Проверяет актуальные лимиты после записи операций, пока бюджет заблокирован. */
	public void checkNotifications(Integer userId, Integer budgetId) {
		BigDecimal budgetAmount = lockBudget(userId, budgetId);
		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);
		toResponsesAndNotify(userId, budgetId, categories, budgetAmount);
	}

	/** Передает уже рассчитанные суммы без округления процента использования. */
	void notifyLimits(Integer userId, Integer budgetId, List<CategoryResponse> responses) {
		for (CategoryResponse response : responses.stream()
				.sorted(Comparator.comparing(CategoryResponse::categoryId))
				.toList()) {
			notificationService.checkCategoryLimit(
					userId, budgetId, response.categoryId().intValue(), response.spentAmount(), response.limitAmount());
		}
	}

	/** Возвращает все категории бюджета. */
	public List<CategoryResponse> getCategories(Integer userId, Integer budgetId) {

		BigDecimal budgetAmount = lockBudgetForRead(userId, budgetId);

		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);

		return toResponses(userId, categories, budgetAmount);
	}

	/** Возвращает конкретную категорию бюджета. */
	public CategoryResponse getCategory(Integer userId, Integer budgetId, Integer categoryId) {

		BigDecimal budgetAmount = lockBudgetForRead(userId, budgetId);

		Category category = findCategory(budgetId, categoryId);

		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);

		return toResponse(
				userId, category, calculateAmounts(categories, budgetAmount).get(category));
	}

	/** Изменяет название и лимит категории. */
	public CategoryResponse updateCategory(
			Integer userId, Integer budgetId, Integer categoryId, UpdateCategoryRequest request) {

		BigDecimal budgetAmount = lockBudget(userId, budgetId);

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

		validateLimits(categories, budgetAmount);

		Category saved = categoryRepository.saveAndFlush(category);

		return responseAfterChange(userId, budgetId, categories, budgetAmount, saved);
	}

	/** Удаляет категорию. */
	public void deleteCategory(Integer userId, Integer budgetId, Integer categoryId) {

		BigDecimal budgetAmount = lockBudget(userId, budgetId);

		Category category = findCategory(budgetId, categoryId);

		List<Category> categories = new ArrayList<>(categoryRepository.findAllByBudgetId(budgetId));

		categories.removeIf(item -> item.getId().equals(categoryId));

		validateLimits(categories, budgetAmount);

		categoryRepository.delete(category);
		categoryRepository.flush();
		toResponsesAndNotify(userId, budgetId, categories, budgetAmount);
	}

	/** Перераспределяет лимиты всех категорий бюджета. */
	public List<CategoryResponse> updateLimits(Integer userId, Integer budgetId, UpdateCategoryLimitsRequest request) {

		BigDecimal budgetAmount = lockBudget(userId, budgetId);

		validateRequest(request);

		LimitType type = LimitType.fromId(request.limitTypeId());

		List<Category> categories = categoryRepository.findAllByBudgetId(budgetId);

		applyLimits(categories, type, request.limits());

		validateLimits(categories, budgetAmount);

		List<Category> savedCategories = categoryRepository.saveAllAndFlush(categories);

		return toResponsesAndNotify(userId, budgetId, savedCategories, budgetAmount);
	}

	/** Удаляет процентную категорию с перераспределением лимитов. */
	public void deleteCategoryWithRedistribution(
			Integer userId, Integer budgetId, Integer categoryId, UpdateCategoryLimitsRequest request) {

		BigDecimal budgetAmount = lockBudget(userId, budgetId);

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

		validateLimits(categories, budgetAmount);

		categoryRepository.delete(category);

		List<Category> savedCategories = categoryRepository.saveAllAndFlush(categories);
		toResponsesAndNotify(userId, budgetId, savedCategories, budgetAmount);
	}

	/**
	 * Проверяет допустимость новой суммы бюджета.
	 * Вызывающий сервис должен предварительно заблокировать строку бюджета.
	 */
	public void validateBudgetAmount(Integer budgetId, BigDecimal newAmount) {

		BigDecimal totalLimits = categoryRepository.sumLimits(budgetId, LimitType.AMOUNT.getId());

		if (totalLimits.compareTo(newAmount) > 0) {
			throw badRequest("Сумма бюджета меньше суммы денежных лимитов");
		}
	}

	/** Блокирует бюджет перед изменением данных. */
	private BigDecimal lockBudget(Integer userId, Integer budgetId) {

		return loadBudgetAmount(userId, budgetId, true);
	}

	/** Блокирует бюджет в разделяемом режиме для чтения. */
	private BigDecimal lockBudgetForRead(Integer userId, Integer budgetId) {

		return loadBudgetAmount(userId, budgetId, false);
	}

	/**
	 * Проверяет принадлежность бюджета пользователю,
	 * получает его сумму и устанавливает необходимую блокировку.
	 */
	private BigDecimal loadBudgetAmount(Integer userId, Integer budgetId, boolean forUpdate) {

		if (userId == null || userId <= 0) {
			throw new UnauthorizedException();
		}

		if (budgetId == null || budgetId <= 0) {
			throw badRequest("Некорректный идентификатор бюджета");
		}

		String sql = forUpdate ? """
				SELECT total_amount
				FROM budget
				WHERE budget_id = ? AND user_id = ?
				FOR UPDATE
				""" : """
				SELECT total_amount
				FROM budget
				WHERE budget_id = ? AND user_id = ?
				FOR SHARE
				""";

		List<BigDecimal> amounts =
				jdbcTemplate.query(sql, (rs, rowNum) -> rs.getBigDecimal("total_amount"), budgetId, userId);

		if (amounts.isEmpty()) {
			throw new ResourceNotFoundException("Бюджет не найден");
		}

		return amounts.getFirst();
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

	/** Рассчитывает денежные эквиваленты всех лимитов. */
	private Map<Category, BigDecimal> calculateAmounts(List<Category> categories, BigDecimal budgetAmount) {

		Map<Category, BigDecimal> amounts = new HashMap<>();

		if (categories.isEmpty()) {
			return amounts;
		}

		// Денежные лимиты уже выражены в рублях.
		if (categories.getFirst().getLimitTypeId() == LimitType.AMOUNT.getId()) {

			for (Category category : categories) {
				amounts.put(category, category.getLimitValue());
			}

			return amounts;
		}

		Map<Category, BigDecimal> remainders = new HashMap<>();

		BigDecimal exactTotal = BigDecimal.ZERO;
		BigDecimal roundedTotal = BigDecimal.ZERO;

		// Сначала округляем точные значения вниз.
		for (Category category : categories) {
			BigDecimal exact = budgetAmount.multiply(category.getLimitValue()).movePointLeft(2);

			BigDecimal rounded = exact.setScale(2, RoundingMode.DOWN);

			amounts.put(category, rounded);

			remainders.put(category, exact.subtract(rounded));

			exactTotal = exactTotal.add(exact);
			roundedTotal = roundedTotal.add(rounded);
		}

		// Определяем количество нераспределённых копеек.
		int remaining = exactTotal
				.setScale(2, RoundingMode.HALF_UP)
				.subtract(roundedTotal)
				.movePointRight(2)
				.intValueExact();

		// Приоритет у большего остатка, при равенстве — меньший ID.
		List<Category> sorted = categories.stream()
				.sorted(Comparator.comparing((Category category) -> remainders.get(category))
						.reversed()
						.thenComparing(Category::getId))
				.toList();

		for (int i = 0; i < remaining; i++) {
			Category category = sorted.get(i);

			amounts.put(category, amounts.get(category).add(ONE_KOPECK));
		}

		return amounts;
	}

	/** Формирует ответ для одной категории с получением её расходов. */
	private CategoryResponse toResponse(Integer userId, Category category, BigDecimal limitAmount) {

		BigDecimal spentAmount = loadSpent(userId, category.getBudgetId()).stream()
				.filter(row -> category.getId().equals(row.getCategoryId()))
				.map(CategoryRepository.CategorySpent::getSpentAmount)
				.findFirst()
				.orElse(BigDecimal.ZERO);

		return toResponse(category, limitAmount, spentAmount);
	}

	/** Преобразует категорию и рассчитанные суммы в DTO ответа. */
	private CategoryResponse toResponse(Category category, BigDecimal limitAmount, BigDecimal spentAmount) {

		BigDecimal remainingAmount = limitAmount.subtract(spentAmount);

		return new CategoryResponse(
				category.getId().longValue(),
				category.getName(),
				category.getLimitTypeId(),
				category.getLimitValue(),
				limitAmount,
				spentAmount,
				remainingAmount);
	}

	/** Формирует ответы для всех категорий бюджета. */
	private List<CategoryResponse> toResponses(Integer userId, List<Category> categories, BigDecimal budgetAmount) {

		if (categories.isEmpty()) {
			return List.of();
		}

		return summarize(userId, categories.getFirst().getBudgetId(), categories, budgetAmount)
				.categories();
	}

	/** Использует тот же снимок для ответа на изменение и проверки порогов. */
	private List<CategoryResponse> toResponsesAndNotify(
			Integer userId, Integer budgetId, List<Category> categories, BigDecimal budgetAmount) {
		List<CategoryResponse> responses = toResponses(userId, categories, budgetAmount);
		notifyLimits(userId, budgetId, responses);
		return responses;
	}

	/** Выбирает измененную категорию из общего снимка расходов. */
	private CategoryResponse responseAfterChange(
			Integer userId, Integer budgetId, List<Category> categories, BigDecimal budgetAmount, Category saved) {
		return toResponsesAndNotify(userId, budgetId, categories, budgetAmount).stream()
				.filter(response -> response.categoryId().equals(saved.getId().longValue()))
				.findFirst()
				.orElseThrow();
	}

	/** Вызывается внутри транзакции после проверки владельца и блокировки бюджета. */
	BudgetSummary summarizeBudget(Integer userId, Integer budgetId, BigDecimal budgetAmount) {
		return summarize(userId, budgetId, categoryRepository.findAllByBudgetId(budgetId), budgetAmount);
	}

	/** Итог и суммы по категориям получаем из одного снимка операций. */
	private BudgetSummary summarize(
			Integer userId, Integer budgetId, List<Category> categories, BigDecimal budgetAmount) {
		Map<Category, BigDecimal> amounts = calculateAmounts(categories, budgetAmount);
		Map<Integer, BigDecimal> spentByCategory = new HashMap<>();
		BigDecimal total = BigDecimal.ZERO;
		for (var row : loadSpent(userId, budgetId)) {
			total = total.add(row.getSpentAmount());
			if (row.getCategoryId() != null) {
				spentByCategory.put(row.getCategoryId(), row.getSpentAmount());
			}
		}

		List<CategoryResponse> responses = categories.stream()
				.map(category -> toResponse(
						category,
						amounts.get(category),
						spentByCategory.getOrDefault(category.getId(), BigDecimal.ZERO)))
				.toList();
		return new BudgetSummary(total, responses);
	}

	/** Вычисляет UTC-границы календарного месяца в Java, а не в PostgreSQL. */
	private List<CategoryRepository.CategorySpent> loadSpent(Integer userId, Integer budgetId) {
		LocalDate month = jdbcTemplate.queryForObject(
				"SELECT month FROM budget WHERE budget_id = ? AND user_id = ?", LocalDate.class, budgetId, userId);
		YearMonth period = YearMonth.from(month);
		return categoryRepository.findSpentByBudget(
				userId,
				budgetId,
				TransactionDates.startOfDayUtc(period.atDay(1), operationsZone),
				TransactionDates.startOfDayUtc(period.plusMonths(1).atDay(1), operationsZone));
	}

	record BudgetSummary(BigDecimal spentAmount, List<CategoryResponse> categories) {}

	/** Формирует ошибку 400. */
	private ResponseStatusException badRequest(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
