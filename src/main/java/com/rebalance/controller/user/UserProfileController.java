package com.rebalance.controller.user;

import com.rebalance.dto.request.user.UpdateUserProfileRequest;
import com.rebalance.dto.response.user.UserProfileResponse;
import com.rebalance.service.user.UserProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** HTTP-эндпоинты профиля текущего пользователя. */
@RestController
@RequestMapping("/users/me")
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Профиль", description = "Просмотр и обновление собственного профиля")
public class UserProfileController {

	private final UserProfileService profileService;

	/** Создаёт контроллер профиля. */
	public UserProfileController(UserProfileService profileService) {
		this.profileService = profileService;
	}

	/** Возвращает профиль авторизованного пользователя. */
	@GetMapping
	@Operation(summary = "Получить свой профиль")
	@ApiResponse(responseCode = "200", description = "Данные профиля")
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	public UserProfileResponse getProfile(Principal principal) {
		return profileService.getProfile(currentUserId(principal)).orElseThrow(UserProfileController::unauthorized);
	}

	/** Изменяет имя, фамилию и ссылку на фото авторизованного пользователя. */
	@PutMapping
	@Operation(summary = "Обновить свой профиль")
	@ApiResponse(responseCode = "200", description = "Обновлённые данные профиля")
	@ApiResponse(responseCode = "400", description = "Некорректные данные профиля", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	public UserProfileResponse updateProfile(
			Principal principal, @Valid @RequestBody UpdateUserProfileRequest request) {
		return profileService
				.updateProfile(currentUserId(principal), request)
				.orElseThrow(UserProfileController::unauthorized);
	}

	/** Читает идентификатор пользователя из подтверждённой сервером аутентификации. */
	private static int currentUserId(Principal principal) {
		if (principal != null) {
			try {
				int userId = Integer.parseInt(principal.getName());
				if (userId > 0) {
					return userId;
				}
			} catch (NumberFormatException exception) {
				throw unauthorized();
			}
		}
		throw unauthorized();
	}

	/** Создаёт ответ для отсутствующей или недействительной аутентификации. */
	private static ResponseStatusException unauthorized() {
		return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Требуется авторизация");
	}
}
