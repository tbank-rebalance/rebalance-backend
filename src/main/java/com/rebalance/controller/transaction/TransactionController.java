package com.rebalance.controller.transaction;

import com.rebalance.dto.request.transaction.TransactionFilter;
import com.rebalance.dto.request.transaction.UpdateTransactionCategoryRequest;
import com.rebalance.dto.response.transaction.TransactionImportResponse;
import com.rebalance.dto.response.transaction.TransactionPageResponse;
import com.rebalance.dto.response.transaction.TransactionResponse;
import com.rebalance.service.transaction.BankImportUnavailableException;
import com.rebalance.service.transaction.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.security.Principal;
import java.time.YearMonth;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** HTTP-эндпоинты для просмотра, классификации и импорта транзакций. */
@RestController
@RequestMapping("/transactions")
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Транзакции", description = "Список операций, смена категории и банковский импорт")
public class TransactionController {

	private final TransactionService transactionService;

	/** Создаёт контроллер транзакций. */
	public TransactionController(TransactionService transactionService) {
		this.transactionService = transactionService;
	}

	/** Возвращает операции пользователя. */
	@GetMapping
	@Operation(summary = "Получить список транзакций")
	@ApiResponse(responseCode = "200", description = "Страница операций")
	@ApiResponse(responseCode = "400", description = "Некорректные фильтры", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	public TransactionPageResponse listTransactions(
			Principal principal,
			@Valid @ModelAttribute @ParameterObject TransactionFilter filter,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return transactionService.findTransactions(currentUserId(principal), filter, page, size);
	}

	/** Возвращает операцию после смены категории. */
	@PutMapping("/{transactionId}/category")
	@Operation(summary = "Изменить категорию транзакции")
	@ApiResponse(responseCode = "200", description = "Категория изменена")
	@ApiResponse(responseCode = "400", description = "Некорректный идентификатор или запрос", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	@ApiResponse(responseCode = "404", description = "Операция или категория недоступна", content = @Content)
	public TransactionResponse updateCategory(
			Principal principal,
			@PathVariable @Positive int transactionId,
			@Valid @RequestBody UpdateTransactionCategoryRequest request) {
		return transactionService.updateCategory(currentUserId(principal), transactionId, request);
	}

	/** Возвращает результат импорта банковских операций. */
	@PostMapping("/import")
	@Operation(summary = "Импортировать банковские операции")
	@ApiResponse(responseCode = "200", description = "Импорт завершён")
	@ApiResponse(responseCode = "400", description = "Месяц не указан или имеет неверный формат", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	@ApiResponse(responseCode = "404", description = "Привязка к псевдобанку отсутствует", content = @Content)
	@ApiResponse(responseCode = "500", description = "Внутренняя ошибка при импорте", content = @Content)
	@ApiResponse(
			responseCode = "503",
			description = "Банковский сервис временно недоступен",
			content = @Content,
			headers =
					@Header(
							name = HttpHeaders.RETRY_AFTER,
							description = "Задержка перед повтором в секундах",
							schema =
									@Schema(
											type = "integer",
											example = BankImportUnavailableException.RETRY_AFTER_SECONDS)))
	public TransactionImportResponse importTransactions(
			Principal principal, @RequestParam @DateTimeFormat(pattern = "uuuu-MM") YearMonth month) {
		return transactionService.importTransactions(currentUserId(principal), month);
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
				throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
			}
		}
		throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
	}
}
