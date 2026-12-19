package com.rebalance.controller.goal;

import com.rebalance.common.exception.UnauthorizedException;
import com.rebalance.controller.CurrentUser;
import com.rebalance.dto.request.goal.ContributeGoalRequest;
import com.rebalance.dto.request.goal.SaveGoalRequest;
import com.rebalance.dto.response.goal.GoalResponse;
import com.rebalance.service.goal.GoalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** HTTP-эндпоинты целей накоплений текущего пользователя. */
@RestController
@RequestMapping("/goals")
@Tag(name = "Цели накоплений")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
public class GoalController {

	private final GoalService goals;

	/** Создаёт контроллер целей. */
	public GoalController(GoalService goals) {
		this.goals = goals;
	}

	/** Создаёт цель текущего пользователя. */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Создать цель накоплений")
	@ApiResponse(responseCode = "201", description = "Цель создана")
	@ApiResponse(responseCode = "400", description = "Некорректные параметры цели", content = @Content)
	public GoalResponse create(Principal principal, @Valid @RequestBody SaveGoalRequest request) {
		return goals.create(CurrentUser.requireId(principal, UnauthorizedException::new), request);
	}

	/** Возвращает цели текущего пользователя. */
	@GetMapping
	@Operation(summary = "Получить список своих целей накоплений")
	@ApiResponse(responseCode = "200", description = "Список целей")
	public List<GoalResponse> list(Principal principal) {
		return goals.list(CurrentUser.requireId(principal, UnauthorizedException::new));
	}

	/** Возвращает одну цель текущего пользователя. */
	@GetMapping("/{goalId}")
	@Operation(summary = "Получить свою цель накоплений")
	@ApiResponse(responseCode = "200", description = "Данные цели")
	@ApiResponse(responseCode = "404", description = "Цель не найдена", content = @Content)
	public GoalResponse get(Principal principal, @PathVariable int goalId) {
		return goals.get(CurrentUser.requireId(principal, UnauthorizedException::new), goalId);
	}

	/** Обновляет параметры цели текущего пользователя. */
	@PutMapping("/{goalId}")
	@Operation(summary = "Изменить свою цель накоплений")
	@ApiResponse(responseCode = "200", description = "Цель обновлена")
	@ApiResponse(responseCode = "400", description = "Некорректные параметры цели", content = @Content)
	@ApiResponse(responseCode = "404", description = "Цель не найдена", content = @Content)
	public GoalResponse update(
			Principal principal, @PathVariable int goalId, @Valid @RequestBody SaveGoalRequest request) {
		return goals.update(CurrentUser.requireId(principal, UnauthorizedException::new), goalId, request);
	}

	/** Пополняет свою цель; повтор с тем же ключом не меняет баланс. */
	@PostMapping("/{goalId}/contributions")
	@Operation(
			summary = "Пополнить свою цель накоплений",
			description =
					"Передайте уникальный Idempotency-Key и используйте его повторно только для того же пополнения.")
	@ApiResponse(responseCode = "200", description = "Актуальное состояние цели")
	@ApiResponse(responseCode = "400", description = "Некорректная сумма или ключ пополнения", content = @Content)
	@ApiResponse(responseCode = "404", description = "Цель не найдена", content = @Content)
	@ApiResponse(responseCode = "409", description = "Ключ уже использован для другого пополнения", content = @Content)
	public GoalResponse contribute(
			Principal principal,
			@PathVariable int goalId,
			@RequestHeader("Idempotency-Key") @NotBlank @Size(max = 255) @Pattern(regexp = "[!-~]+") String key,
			@Valid @RequestBody ContributeGoalRequest request) {
		return goals.contribute(
				CurrentUser.requireId(principal, UnauthorizedException::new), goalId, key, request.amount());
	}

	/** Удаляет цель текущего пользователя. */
	@DeleteMapping("/{goalId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Удалить свою цель накоплений")
	@ApiResponse(responseCode = "204", description = "Цель удалена", content = @Content)
	@ApiResponse(responseCode = "404", description = "Цель не найдена", content = @Content)
	public void delete(Principal principal, @PathVariable int goalId) {
		goals.delete(CurrentUser.requireId(principal, UnauthorizedException::new), goalId);
	}
}
