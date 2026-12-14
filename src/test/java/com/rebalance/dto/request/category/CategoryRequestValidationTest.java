package com.rebalance.dto.request.category;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rebalance.entity.category.LimitType;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Тесты валидации запросов управления категориями. */
class CategoryRequestValidationTest {

	private static ValidatorFactory factory;
	private static Validator validator;

	@BeforeAll
	static void setUp() {
		factory = Validation.buildDefaultValidatorFactory();
		validator = factory.getValidator();
	}

	@AfterAll
	static void tearDown() {
		factory.close();
	}

	// CreateCategoryRequest

	@Test
	void shouldAcceptValidCreateRequest() {
		var request = new CreateCategoryRequest("Продукты", LimitType.AMOUNT, new BigDecimal("20000.00"));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectNullName() {
		var request = new CreateCategoryRequest(null, LimitType.AMOUNT, new BigDecimal("1000.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectBlankName() {
		var request = new CreateCategoryRequest("   ", LimitType.AMOUNT, new BigDecimal("1000.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectTooLongName() {
		var request = new CreateCategoryRequest("А".repeat(101), LimitType.AMOUNT, new BigDecimal("1000.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectNullLimitType() {
		var request = new CreateCategoryRequest("Продукты", null, new BigDecimal("1000.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectNullLimitValue() {
		var request = new CreateCategoryRequest("Продукты", LimitType.AMOUNT, null);

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectNegativeLimit() {
		var request = new CreateCategoryRequest("Продукты", LimitType.AMOUNT, new BigDecimal("-100.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldAcceptZeroLimit() {
		var request = new CreateCategoryRequest("Продукты", LimitType.AMOUNT, BigDecimal.ZERO);

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectExcessiveFractionDigits() {
		var request = new CreateCategoryRequest("Продукты", LimitType.AMOUNT, new BigDecimal("100.123"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectExcessiveIntegerDigits() {
		var request = new CreateCategoryRequest("Продукты", LimitType.AMOUNT, new BigDecimal("10000000000.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldAcceptMaximumLimit() {
		var request = new CreateCategoryRequest("Продукты", LimitType.AMOUNT, new BigDecimal("9999999999.99"));

		assertTrue(validator.validate(request).isEmpty());
	}

	// UpdateCategoryRequest

	@Test
	void shouldAcceptValidUpdateRequest() {
		var request = new UpdateCategoryRequest("Питание", new BigDecimal("15000.00"));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectBlankUpdatedName() {
		var request = new UpdateCategoryRequest("", new BigDecimal("1000.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectNegativeUpdatedLimit() {
		var request = new UpdateCategoryRequest("Продукты", new BigDecimal("-1.00"));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectNullUpdatedLimit() {
		var request = new UpdateCategoryRequest("Продукты", null);

		assertFalse(validator.validate(request).isEmpty());
	}

	// UpdateCategoryLimitsRequest

	@Test
	void shouldAcceptValidRedistributionRequest() {
		var request = new UpdateCategoryLimitsRequest(
				LimitType.PERCENT,
				Map.of(
						1, new BigDecimal("60.00"),
						2, new BigDecimal("40.00")));

		assertTrue(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectEmptyLimits() {
		var request = new UpdateCategoryLimitsRequest(LimitType.PERCENT, Map.of());

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectNullLimits() {
		var request = new UpdateCategoryLimitsRequest(LimitType.PERCENT, null);

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectNullRedistributionType() {
		var request = new UpdateCategoryLimitsRequest(null, Map.of(1, new BigDecimal("100.00")));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectInvalidCategoryId() {
		var request = new UpdateCategoryLimitsRequest(LimitType.PERCENT, Map.of(-1, new BigDecimal("100.00")));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectNegativeRedistributionLimit() {
		var request = new UpdateCategoryLimitsRequest(LimitType.PERCENT, Map.of(1, new BigDecimal("-10.00")));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectInvalidRedistributionPrecision() {
		var request = new UpdateCategoryLimitsRequest(LimitType.PERCENT, Map.of(1, new BigDecimal("100.123")));

		assertFalse(validator.validate(request).isEmpty());
	}
}
