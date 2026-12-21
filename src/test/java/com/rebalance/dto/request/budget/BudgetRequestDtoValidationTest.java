package com.rebalance.dto.request.budget;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Тесты валидации DTO запросов бюджета и категорий */
class BudgetRequestDtoValidationTest {

	private static ValidatorFactory validatorFactory;
	private static Validator validator;

	@BeforeAll
	static void setUp() {
		validatorFactory = Validation.buildDefaultValidatorFactory();
		validator = validatorFactory.getValidator();
	}

	@AfterAll
	static void tearDown() {
		validatorFactory.close();
	}

	// CreateBudgetRequest

	@Test
	void createBudget_withValidData_isValid() {
		CreateBudgetRequest request = new CreateBudgetRequest(YearMonth.of(2026, 12), new BigDecimal("50000.00"));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void createBudget_withNullFields_isInvalid() {
		CreateBudgetRequest request = new CreateBudgetRequest(null, null);

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void createBudget_withNegativeAmount_isInvalid() {
		CreateBudgetRequest request = new CreateBudgetRequest(YearMonth.of(2026, 12), new BigDecimal("-100.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void createBudget_withMoreThanTwoDecimalPlaces_isInvalid() {
		CreateBudgetRequest request = new CreateBudgetRequest(YearMonth.of(2026, 12), new BigDecimal("100.123"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void createBudget_withZeroAmount_isValid() {
		CreateBudgetRequest request = new CreateBudgetRequest(YearMonth.of(2026, 12), BigDecimal.ZERO);

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void createBudget_withZeroYear_isInvalid() {
		CreateBudgetRequest request = new CreateBudgetRequest(YearMonth.of(0, 1), new BigDecimal("50000.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void createBudget_withMinimumYear_isValid() {
		CreateBudgetRequest request = new CreateBudgetRequest(YearMonth.of(1, 1), new BigDecimal("50000.00"));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void createBudget_withMaximumYear_isValid() {
		CreateBudgetRequest request = new CreateBudgetRequest(YearMonth.of(9999, 12), new BigDecimal("50000.00"));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void createBudget_withYearAbove9999_isInvalid() {
		CreateBudgetRequest request = new CreateBudgetRequest(YearMonth.of(10000, 1), new BigDecimal("50000.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	// UpdateBudgetRequest

	@Test
	void updateBudget_withValidData_isValid() {
		UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal("60000.00"), 0L);

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void updateBudget_withNegativeAmount_isInvalid() {
		UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal("-100.00"), 0L);

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void updateBudget_withNullAmount_isInvalid() {
		UpdateBudgetRequest request = new UpdateBudgetRequest(null, 0L);

		assertFalse(validator.validate(request).isEmpty());
	}

	// CreateCategoryRequest

	@Test
	void createCategory_withValidPercentLimit_isValid() {
		CreateCategoryRequest request = new CreateCategoryRequest("Продукты", 1, new BigDecimal("30.00"));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void createCategory_withPercentLimitAbove100_isInvalid() {
		CreateCategoryRequest request = new CreateCategoryRequest("Продукты", 1, new BigDecimal("100.01"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void createCategory_withPercentLimitEqual100_isValid() {
		CreateCategoryRequest request = new CreateCategoryRequest("Продукты", 1, new BigDecimal("100.00"));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void createCategory_withAmountLimitAbove100_isValid() {
		CreateCategoryRequest request = new CreateCategoryRequest("Продукты", 2, new BigDecimal("15000.00"));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void createCategory_withBlankName_isInvalid() {
		CreateCategoryRequest request = new CreateCategoryRequest("   ", 1, new BigDecimal("30.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void createCategory_withNameLongerThan100Characters_isInvalid() {
		CreateCategoryRequest request = new CreateCategoryRequest("А".repeat(101), 1, new BigDecimal("30.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void createCategory_withInvalidLimitType_isInvalid() {
		CreateCategoryRequest request = new CreateCategoryRequest("Продукты", 3, new BigDecimal("30.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void createCategory_withNegativeLimitValue_isInvalid() {
		CreateCategoryRequest request = new CreateCategoryRequest("Продукты", 2, new BigDecimal("-100.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	// UpdateCategoryRequest

	@Test
	void updateCategory_withValidData_isValid() {
		UpdateCategoryRequest request = new UpdateCategoryRequest("Развлечения", 1, new BigDecimal("20.00"));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void updateCategory_withPercentLimitAbove100_isInvalid() {
		UpdateCategoryRequest request = new UpdateCategoryRequest("Развлечения", 1, new BigDecimal("110.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void updateCategory_withInvalidLimitType_isInvalid() {
		UpdateCategoryRequest request = new UpdateCategoryRequest("Развлечения", 0, new BigDecimal("20.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void createCategory_withPercentRedistribution_isValid() {
		CreateCategoryRequest request =
				new CreateCategoryRequest("Продукты", 1, new BigDecimal("40.00"), Map.of(1, new BigDecimal("60.00")));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void createCategory_withAmountRedistribution_isInvalid() {
		CreateCategoryRequest request =
				new CreateCategoryRequest("Продукты", 2, new BigDecimal("400.00"), Map.of(1, new BigDecimal("600.00")));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void updateLimits_withValidData_isValid() {
		UpdateCategoryLimitsRequest request = new UpdateCategoryLimitsRequest(
				1,
				Map.of(
						1, new BigDecimal("60.00"),
						2, new BigDecimal("40.00")));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void updateLimits_withInvalidType_isInvalid() {
		UpdateCategoryLimitsRequest request = new UpdateCategoryLimitsRequest(3, Map.of(1, new BigDecimal("100.00")));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void updateLimits_withNegativeValue_isInvalid() {
		UpdateCategoryLimitsRequest request = new UpdateCategoryLimitsRequest(1, Map.of(1, new BigDecimal("-10.00")));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void updateLimits_withInvalidCategoryId_isInvalid() {
		UpdateCategoryLimitsRequest request = new UpdateCategoryLimitsRequest(1, Map.of(0, new BigDecimal("100.00")));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void updateLimits_withNullLimits_isInvalid() {
		UpdateCategoryLimitsRequest request = new UpdateCategoryLimitsRequest(1, null);

		assertFalse(validator.validate(request).isEmpty());
	}
}
