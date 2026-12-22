package com.rebalance.controller.transaction;

import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.dto.request.transaction.ClassificationRuleRequest;
import com.rebalance.dto.response.transaction.ClassificationRuleResponse;
import com.rebalance.service.transaction.ClassificationRuleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** HTTP API управления правилами классификации транзакций. */
@RestController
@RequestMapping("/api/budgets/{budgetId}/classification-rules")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Правила классификации", description = "Управление автоматическим назначением категорий")
public class ClassificationRuleController {

	private final ClassificationRuleService ruleService;

	public ClassificationRuleController(ClassificationRuleService ruleService) {
		this.ruleService = ruleService;
	}

	/** Возвращает правила классификации бюджета. */
	@GetMapping
	@Operation(summary = "Получить правила классификации")
	@ApiResponse(responseCode = "200", description = "Правила получены")
	@ApiResponse(responseCode = "400", description = "Некорректный идентификатор бюджета", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	@ApiResponse(responseCode = "404", description = "Бюджет не найден", content = @Content)
	public List<ClassificationRuleResponse> getRules(Principal principal, @PathVariable @Positive int budgetId) {

		return ruleService.getRules(currentUserId(principal), budgetId);
	}

	/** Создаёт правило классификации. */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Создать правило классификации")
	@ApiResponse(responseCode = "201", description = "Правило создано")
	@ApiResponse(responseCode = "400", description = "Некорректные данные", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	@ApiResponse(responseCode = "404", description = "Бюджет или категория не найдены", content = @Content)
	public ClassificationRuleResponse createRule(
			Principal principal,
			@PathVariable @Positive int budgetId,
			@Valid @RequestBody ClassificationRuleRequest request) {

		return ruleService.createRule(currentUserId(principal), budgetId, request);
	}

	/** Изменяет правило классификации. */
	@PutMapping("/{ruleId}")
	@Operation(summary = "Изменить правило классификации")
	@ApiResponse(responseCode = "200", description = "Правило изменено")
	@ApiResponse(responseCode = "400", description = "Некорректные данные", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	@ApiResponse(responseCode = "404", description = "Бюджет, правило или категория не найдены", content = @Content)
	public ClassificationRuleResponse updateRule(
			Principal principal,
			@PathVariable @Positive int budgetId,
			@PathVariable @Positive int ruleId,
			@Valid @RequestBody ClassificationRuleRequest request) {

		return ruleService.updateRule(currentUserId(principal), budgetId, ruleId, request);
	}

	/** Удаляет правило классификации. */
	@DeleteMapping("/{ruleId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Удалить правило классификации")
	@ApiResponse(responseCode = "204", description = "Правило удалено")
	@ApiResponse(responseCode = "400", description = "Некорректный идентификатор", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	@ApiResponse(responseCode = "404", description = "Бюджет или правило не найдены", content = @Content)
	public void deleteRule(
			Principal principal, @PathVariable @Positive int budgetId, @PathVariable @Positive int ruleId) {

		ruleService.deleteRule(currentUserId(principal), budgetId, ruleId);
	}

	/** Получает идентификатор пользователя из контекста аутентификации. */
	private static int currentUserId(Principal principal) {
		if (principal != null) {
			try {
				int userId = Integer.parseInt(principal.getName());

				if (userId > 0) {
					return userId;
				}
			} catch (NumberFormatException exception) {
				throw new UnauthorizedException();
			}
		}

		throw new UnauthorizedException();
	}
}
