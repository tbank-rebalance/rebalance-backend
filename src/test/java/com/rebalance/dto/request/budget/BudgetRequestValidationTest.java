package com.rebalance.dto.request.budget;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.YearMonth;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Тесты валидации запросов управления бюджетом. */
class BudgetRequestValidationTest {
	private static final YearMonth MONTH = YearMonth.of(2026, 12);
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

	@ParameterizedTest
	@ValueSource(strings = {"0", "0.01", "1", "100.50", "50000.00", "9999999999.99"})
	void shouldAcceptValidCreateBudgetAmount(String amount) {
		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, new BigDecimal(amount));

		assertTrue(validator.validate(request).isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = {"-1", "-50000.00", "0.001", "100.123", "10000000000.00"})
	void shouldRejectInvalidCreateBudgetAmount(String amount) {
		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, new BigDecimal(amount));

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectCreateRequestWithoutMonth() {
		CreateBudgetRequest request = new CreateBudgetRequest(null, new BigDecimal("50000.00"));

		assertTrue(validator.validate(request).stream()
				.anyMatch(violation -> violation.getPropertyPath().toString().equals("month")));
	}

	@Test
	void shouldRejectCreateRequestWithoutAmount() {
		CreateBudgetRequest request = new CreateBudgetRequest(MONTH, null);

		assertTrue(validator.validate(request).stream()
				.anyMatch(violation -> violation.getPropertyPath().toString().equals("totalAmount")));
	}

	@ParameterizedTest
	@ValueSource(strings = {"0", "0.01", "1", "75000.00", "9999999999.99"})
	void shouldAcceptValidUpdateBudgetAmount(String amount) {
		UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal(amount), 0L);

		assertTrue(validator.validate(request).isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = {"-100", "0.001", "50000.123", "10000000000.00"})
	void shouldRejectInvalidUpdateBudgetAmount(String amount) {
		UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal(amount), 0L);

		assertFalse(validator.validate(request).isEmpty());
	}

	@Test
	void shouldRejectUpdateRequestWithoutAmount() {
		UpdateBudgetRequest request = new UpdateBudgetRequest(null, 0L);

		assertTrue(validator.validate(request).stream()
				.anyMatch(violation -> violation.getPropertyPath().toString().equals("totalAmount")));
	}

	@Test
	void shouldRejectUpdateWithoutVersion() {
		UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal("1000.00"), null);

		assertTrue(validator.validate(request).stream()
				.anyMatch(violation -> violation.getPropertyPath().toString().equals("expectedVersion")));
	}

	@Test
	void shouldRejectNegativeVersion() {
		UpdateBudgetRequest request = new UpdateBudgetRequest(new BigDecimal("1000.00"), -1L);

		assertTrue(validator.validate(request).stream()
				.anyMatch(violation -> violation.getPropertyPath().toString().equals("expectedVersion")));
	}
}
