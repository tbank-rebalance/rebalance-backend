package com.rebalance.dto.request.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

/**
 * Новые данные профиля текущего пользователя.
 *
 * @param firstName имя
 * @param lastName фамилия
 * @param avatarUrl ссылка на фотографию или {@code null} для её удаления
 */
public record UpdateUserProfileRequest(
		@Schema(description = "Имя пользователя", example = "Иван") @NotBlank @Size(max = 100)
		String firstName,

		@Schema(description = "Фамилия пользователя", example = "Иванов") @NotBlank @Size(max = 100)
		String lastName,

		@Schema(
				description = "Ссылка на фотографию по HTTP или HTTPS. null или отсутствие поля удаляет ссылку.",
				example = "https://example.com/avatar.png")
		@Size(min = 1, max = 500)
		@URL(regexp = "https?://.+", flags = Pattern.Flag.CASE_INSENSITIVE)
		String avatarUrl) {}
