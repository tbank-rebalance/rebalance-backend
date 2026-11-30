package com.rebalance.dto.response.user;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Данные профиля, доступные его владельцу.
 *
 * @param userId идентификатор пользователя
 * @param email адрес электронной почты
 * @param firstName имя
 * @param lastName фамилия
 * @param avatarUrl ссылка на фотографию, если задана
 */
public record UserProfileResponse(
		Integer userId,
		String email,
		String firstName,
		String lastName,

		@Schema(description = "Ссылка на фотографию, если задана", example = "https://example.com/avatar.png")
		String avatarUrl) {}
