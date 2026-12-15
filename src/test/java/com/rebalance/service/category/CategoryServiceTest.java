package com.rebalance.service.category;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;

/** Unit-тесты сервиса управления категориями. */
@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

	private static final Integer USER_ID = 1;
	private static final Integer BUDGET_ID = 1;
	private static final Integer CATEGORY_ID = 1;

	private static final BigDecimal BUDGET_AMOUNT = new BigDecimal("100000.00");

	@Mock
	private CategoryRepository categoryRepository;

	@Mock
	private JdbcTemplate jdbcTemplate;

	@Mock
	private Validator validator;

	@InjectMocks
	private CategoryService categoryService;

	@BeforeEach
	void setUp() {
		lenient()
				.when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(BUDGET_ID), eq(USER_ID)))
				.thenReturn(List.of(BUDGET_AMOUNT));

		lenient().when(validator.validate(any())).thenReturn(Set.of());
	}

	@Test
	void shouldCreateAmountCategory() {
		CreateCategoryRequest request =
				new CreateCategoryRequest("Продукты", LimitType.AMOUNT, new BigDecimal("20000.00"));

		when(categoryRepository.saveAndFlush(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

		CategoryResponse response = categoryService.createCategory(USER_ID, BUDGET_ID, request);

		assertEquals("Продукты", response.name());
		assertEquals(BUDGET_ID, response.budgetId());
		assertEquals(LimitType.AMOUNT, response.limitType());
		assertEquals(new BigDecimal("20000.00"), response.calculatedAmount());

		verify(categoryRepository).saveAndFlush(any(Category.class));
	}

	@Test
	void shouldCreatePercentCategory() {
		CreateCategoryRequest request =
				new CreateCategoryRequest("Продукты", LimitType.PERCENT, new BigDecimal("100.00"));

		when(categoryRepository.saveAndFlush(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

		CategoryResponse response = categoryService.createCategory(USER_ID, BUDGET_ID, request);

		assertEquals(LimitType.PERCENT, response.limitType());
		assertEquals(BUDGET_AMOUNT, response.calculatedAmount());
	}

	@Test
	void shouldRejectDuplicateName() {
		CreateCategoryRequest request =
				new CreateCategoryRequest("Продукты", LimitType.AMOUNT, new BigDecimal("10000.00"));

		when(categoryRepository.existsByBudgetIdAndNameIgnoreCase(BUDGET_ID, "Продукты"))
				.thenReturn(true);

		assertThrows(ConflictException.class, () -> categoryService.createCategory(USER_ID, BUDGET_ID, request));

		verify(categoryRepository, never()).saveAndFlush(any());
	}

	@Test
	void shouldStripCategoryName() {
		CreateCategoryRequest request =
				new CreateCategoryRequest("  Продукты  ", LimitType.AMOUNT, new BigDecimal("10000.00"));

		when(categoryRepository.saveAndFlush(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

		CategoryResponse response = categoryService.createCategory(USER_ID, BUDGET_ID, request);

		assertEquals("Продукты", response.name());
	}

	@Test
	void shouldRejectAmountLimitsAboveBudget() {
		Category existing = new Category(BUDGET_ID, "Жильё", LimitType.AMOUNT.getId(), new BigDecimal("80000.00"));

		when(categoryRepository.findAllByBudgetId(BUDGET_ID)).thenReturn(List.of(existing));

		CreateCategoryRequest request =
				new CreateCategoryRequest("Продукты", LimitType.AMOUNT, new BigDecimal("30000.00"));

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class, () -> categoryService.createCategory(USER_ID, BUDGET_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

		verify(categoryRepository, never()).saveAndFlush(any());
	}

	@Test
	void shouldRejectPercentSumBelow100() {
		CreateCategoryRequest request =
				new CreateCategoryRequest("Продукты", LimitType.PERCENT, new BigDecimal("70.00"));

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class, () -> categoryService.createCategory(USER_ID, BUDGET_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	void shouldRejectPercentAbove100() {
		CreateCategoryRequest request =
				new CreateCategoryRequest("Продукты", LimitType.PERCENT, new BigDecimal("110.00"));

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class, () -> categoryService.createCategory(USER_ID, BUDGET_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	void shouldRejectMixedLimitTypes() {
		Category existing = new Category(BUDGET_ID, "Жильё", LimitType.PERCENT.getId(), new BigDecimal("100.00"));

		when(categoryRepository.findAllByBudgetId(BUDGET_ID)).thenReturn(List.of(existing));

		CreateCategoryRequest request =
				new CreateCategoryRequest("Продукты", LimitType.AMOUNT, new BigDecimal("10000.00"));

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class, () -> categoryService.createCategory(USER_ID, BUDGET_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	void shouldGetCategories() {
		Category category = new Category(BUDGET_ID, "Продукты", LimitType.PERCENT.getId(), new BigDecimal("40.00"));

		when(categoryRepository.findAllByBudgetId(BUDGET_ID)).thenReturn(List.of(category));

		List<CategoryResponse> responses = categoryService.getCategories(USER_ID, BUDGET_ID);

		assertEquals(1, responses.size());
		assertEquals("Продукты", responses.getFirst().name());
		assertEquals(new BigDecimal("40000.00"), responses.getFirst().calculatedAmount());
	}

	@Test
	void shouldGetEmptyCategoryList() {
		assertTrue(categoryService.getCategories(USER_ID, BUDGET_ID).isEmpty());
	}

	@Test
	void shouldGetCategory() {
		Category category = new Category(BUDGET_ID, "Продукты", LimitType.AMOUNT.getId(), new BigDecimal("20000.00"));

		when(categoryRepository.findByIdAndBudgetId(CATEGORY_ID, BUDGET_ID)).thenReturn(Optional.of(category));

		CategoryResponse response = categoryService.getCategory(USER_ID, BUDGET_ID, CATEGORY_ID);

		assertEquals("Продукты", response.name());
		assertEquals(new BigDecimal("20000.00"), response.calculatedAmount());
	}

	@Test
	void shouldRejectMissingCategory() {
		assertThrows(
				ResourceNotFoundException.class, () -> categoryService.getCategory(USER_ID, BUDGET_ID, CATEGORY_ID));
	}

	@Test
	void shouldRejectForeignBudget() {
		when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(BUDGET_ID), eq(USER_ID)))
				.thenReturn(List.of());

		assertThrows(ResourceNotFoundException.class, () -> categoryService.getCategories(USER_ID, BUDGET_ID));

		verifyNoInteractions(categoryRepository);
	}

	@Test
	void shouldRejectUnauthorizedUser() {
		assertThrows(UnauthorizedException.class, () -> categoryService.getCategories(null, BUDGET_ID));

		verifyNoInteractions(categoryRepository);
	}

	@Test
	void shouldUpdateCategory() {
		Category category = new Category(BUDGET_ID, "Продукты", LimitType.AMOUNT.getId(), new BigDecimal("10000.00"));

		when(categoryRepository.findByIdAndBudgetId(CATEGORY_ID, BUDGET_ID)).thenReturn(Optional.of(category));

		when(categoryRepository.findAllByBudgetId(BUDGET_ID)).thenReturn(List.of(category));

		when(categoryRepository.saveAndFlush(category)).thenReturn(category);

		UpdateCategoryRequest request = new UpdateCategoryRequest("Питание", new BigDecimal("15000.00"));

		CategoryResponse response = categoryService.updateCategory(USER_ID, BUDGET_ID, CATEGORY_ID, request);

		assertEquals("Питание", response.name());
		assertEquals(new BigDecimal("15000.00"), response.limitValue());
	}

	@Test
	void shouldRejectDuplicateNameOnUpdate() {
		Category category = new Category(BUDGET_ID, "Продукты", LimitType.AMOUNT.getId(), new BigDecimal("10000.00"));

		when(categoryRepository.findByIdAndBudgetId(CATEGORY_ID, BUDGET_ID)).thenReturn(Optional.of(category));

		when(categoryRepository.existsByBudgetIdAndNameIgnoreCaseAndIdNot(BUDGET_ID, "Жильё", CATEGORY_ID))
				.thenReturn(true);

		UpdateCategoryRequest request = new UpdateCategoryRequest("Жильё", new BigDecimal("10000.00"));

		assertThrows(
				ConflictException.class,
				() -> categoryService.updateCategory(USER_ID, BUDGET_ID, CATEGORY_ID, request));

		verify(categoryRepository, never()).saveAndFlush(any());
	}

	@Test
	void shouldDeleteCategory() {
		Category category = mock(Category.class);

		when(category.getId()).thenReturn(CATEGORY_ID);

		when(categoryRepository.findByIdAndBudgetId(CATEGORY_ID, BUDGET_ID)).thenReturn(Optional.of(category));

		when(categoryRepository.findAllByBudgetId(BUDGET_ID)).thenReturn(List.of(category));

		categoryService.deleteCategory(USER_ID, BUDGET_ID, CATEGORY_ID);

		verify(categoryRepository).delete(category);
	}

	@Test
	void shouldRejectIncompleteRedistribution() {
		Category category = mock(Category.class);

		when(category.getId()).thenReturn(CATEGORY_ID);

		when(categoryRepository.findAllByBudgetId(BUDGET_ID)).thenReturn(List.of(category));

		UpdateCategoryLimitsRequest request =
				new UpdateCategoryLimitsRequest(LimitType.PERCENT, Map.of(2, new BigDecimal("100.00")));

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class, () -> categoryService.updateLimits(USER_ID, BUDGET_ID, request));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}

	@Test
	void shouldAllowBudgetAmountEqualToLimits() {
		when(categoryRepository.sumLimits(BUDGET_ID, LimitType.AMOUNT.getId())).thenReturn(new BigDecimal("80000.00"));

		assertDoesNotThrow(() -> categoryService.validateBudgetAmount(BUDGET_ID, new BigDecimal("80000.00")));
	}

	@Test
	void shouldRejectBudgetAmountBelowLimits() {
		when(categoryRepository.sumLimits(BUDGET_ID, LimitType.AMOUNT.getId())).thenReturn(new BigDecimal("80000.00"));

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class,
				() -> categoryService.validateBudgetAmount(BUDGET_ID, new BigDecimal("60000.00")));

		assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
	}
}
