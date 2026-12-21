package com.rebalance.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.Principal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Проверяет разбор идентификатора и сохранение ошибки вызывающего контроллера. */
class CurrentUserTests {

	/** Принимает только положительный идентификатор в диапазоне int. */
	@Test
	void requiresPositiveIntegerId() {
		var unauthorized = new IllegalStateException("unauthorized");
		assertThat(CurrentUser.requireId(() -> "42", () -> unauthorized)).isEqualTo(42);
		assertThatThrownBy(() -> CurrentUser.requireId(null, () -> unauthorized))
				.isSameAs(unauthorized);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"abc", "0", "-1", "2147483648"})
	void rejectsInvalidId(String name) {
		var unauthorized = new IllegalStateException("unauthorized");
		Principal principal = () -> name;
		assertThatThrownBy(() -> CurrentUser.requireId(principal, () -> unauthorized))
				.isSameAs(unauthorized);
	}
}
