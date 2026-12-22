package com.rebalance.controller.notification;

import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.controller.CurrentUser;
import com.rebalance.dto.response.notification.NotificationPageResponse;
import com.rebalance.dto.response.notification.NotificationResponse;
import com.rebalance.service.notification.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.security.Principal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Notifications", description = "Центр уведомлений")
public class NotificationController {

	private final NotificationService service;

	public NotificationController(NotificationService service) {
		this.service = service;
	}

	@GetMapping
	@Operation(summary = "Получить уведомления текущего пользователя")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Страница уведомлений"),
		@ApiResponse(responseCode = "400", description = "Некорректные параметры страницы"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован")
	})
	public NotificationPageResponse getNotifications(
			Principal principal,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return service.findNotifications(CurrentUser.requireId(principal, UnauthorizedException::new), page, size);
	}

	@PutMapping("/{notificationId}/read")
	@Operation(summary = "Отметить уведомление прочитанным")
	@ApiResponses({
		@ApiResponse(responseCode = "200", description = "Уведомление прочитано"),
		@ApiResponse(responseCode = "400", description = "Некорректный идентификатор"),
		@ApiResponse(responseCode = "401", description = "Пользователь не авторизован"),
		@ApiResponse(responseCode = "404", description = "Уведомление не найдено")
	})
	public NotificationResponse markRead(Principal principal, @PathVariable @Positive int notificationId) {
		return service.markRead(CurrentUser.requireId(principal, UnauthorizedException::new), notificationId);
	}
}
