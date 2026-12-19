package com.rebalance.dto.request.user;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

/** Проверяет ограничения входных данных профиля. */
class UpdateUserProfileRequestTests {

	/** Принимает ссылку на фото по HTTP и HTTPS, а также отсутствие ссылки. */
	@Test
	void acceptsOptionalAvatar() {
		try (var factory = Validation.buildDefaultValidatorFactory()) {
			var validator = factory.getValidator();
			assertThat(validator.validate(new UpdateUserProfileRequest("Иван", "Иванов", null)))
					.isEmpty();
			assertThat(validator.validate(
							new UpdateUserProfileRequest("Иван", "Иванов", "http://example.com/avatar.png")))
					.isEmpty();
			assertThat(validator.validate(
							new UpdateUserProfileRequest("Иван", "Иванов", "https://example.com/avatar.png")))
					.isEmpty();
		}
	}

	/** Отклоняет пустое имя, длинную фамилию и ссылку с неподдерживаемой схемой. */
	@Test
	void rejectsInvalidProfileFields() {
		try (var factory = Validation.buildDefaultValidatorFactory()) {
			var violations = factory.getValidator()
					.validate(new UpdateUserProfileRequest(" ", "а".repeat(101), "file:///tmp/avatar.png"));
			assertThat(violations)
					.extracting(violation -> violation.getPropertyPath().toString())
					.containsExactlyInAnyOrder("firstName", "lastName", "avatarUrl");
		}
	}
}
