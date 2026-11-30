package com.rebalance.controller.transaction;

import com.rebalance.dto.request.transaction.TransactionFilter;
import com.rebalance.dto.request.transaction.UpdateTransactionCategoryRequest;
import com.rebalance.dto.response.transaction.TransactionImportResponse;
import com.rebalance.dto.response.transaction.TransactionResponse;
import com.rebalance.service.transaction.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** HTTP-эндпоинты для просмотра, классификации и импорта транзакций. */
@RestController
@RequestMapping("/transactions")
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
	@ApiResponse(responseCode = "200", description = "Список операций")
	@ApiResponse(responseCode = "400", description = "Некорректные фильтры", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	public List<TransactionResponse> listTransactions(
			@Valid @ModelAttribute @ParameterObject TransactionFilter filter) {
		return transactionService.findTransactions(filter);
	}

	/** Возвращает операцию после смены категории. */
	@PutMapping("/{transactionId}/category")
	@Operation(summary = "Изменить категорию транзакции")
	@ApiResponse(responseCode = "200", description = "Категория изменена")
	@ApiResponse(responseCode = "400", description = "Некорректный идентификатор или запрос", content = @Content)
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	@ApiResponse(responseCode = "404", description = "Операция или категория недоступна", content = @Content)
	public TransactionResponse updateCategory(
			@PathVariable @Positive int transactionId, @Valid @RequestBody UpdateTransactionCategoryRequest request) {
		return transactionService.updateCategory(transactionId, request);
	}

	/** Возвращает результат импорта банковских операций. */
	@PostMapping("/import")
	@Operation(summary = "Импортировать банковские операции")
	@ApiResponse(responseCode = "200", description = "Импорт завершён")
	@ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content)
	@ApiResponse(responseCode = "500", description = "Внутренняя ошибка при импорте", content = @Content)
	@ApiResponse(responseCode = "503", description = "Банковский сервис временно недоступен", content = @Content)
	public TransactionImportResponse importTransactions() {
		return transactionService.importTransactions();
	}
}
