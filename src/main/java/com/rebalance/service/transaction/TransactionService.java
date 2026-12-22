package com.rebalance.service.transaction;

import com.rebalance.dto.request.transaction.TransactionFilter;
import com.rebalance.dto.request.transaction.UpdateTransactionCategoryRequest;
import com.rebalance.dto.response.transaction.TransactionImportResponse;
import com.rebalance.dto.response.transaction.TransactionPageResponse;
import com.rebalance.dto.response.transaction.TransactionResponse;
import com.rebalance.repository.transaction.TransactionRepository;
import com.rebalance.service.budget.CategoryService;
import java.time.YearMonth;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Операции с транзакциями текущего пользователя. */
@Service
public class TransactionService {

	private final TransactionRepository transactionRepository;
	private final PseudobankImportService pseudobankImportService;
	private final CategoryService categoryService;

	/** Создаёт сервис транзакций. */
	public TransactionService(
			TransactionRepository transactionRepository,
			PseudobankImportService pseudobankImportService,
			CategoryService categoryService) {
		this.transactionRepository = transactionRepository;
		this.pseudobankImportService = pseudobankImportService;
		this.categoryService = categoryService;
	}

	/** Возвращает страницу операций пользователя с учётом фильтров. */
	public TransactionPageResponse findTransactions(int userId, TransactionFilter filter, int page, int size) {
		List<TransactionResponse> rows =
				transactionRepository.findTransactions(userId, filter, (long) page * size, size + 1);
		boolean hasNext = rows.size() > size;
		return new TransactionPageResponse(
				List.copyOf(rows.subList(0, Math.min(size, rows.size()))), page, size, hasNext);
	}

	/** Меняет категорию доступной пользователю операции. */
	@Transactional
	public TransactionResponse updateCategory(int userId, int transactionId, UpdateTransactionCategoryRequest request) {
		TransactionResponse updated = transactionRepository
				.updateCategory(userId, transactionId, request.categoryId())
				.orElseThrow(
						() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Операция или категория не найдена"));
		// Перенос возврата может увеличить расход прежней категории, поэтому проверяем весь бюджет.
		int budgetId = transactionRepository.findAssignedBudgetId(userId, transactionId);
		categoryService.checkNotifications(userId, budgetId);
		return updated;
	}

	/** Запускает импорт банковских операций пользователя за выбранный месяц. */
	public TransactionImportResponse importTransactions(int userId, YearMonth month) {
		return pseudobankImportService.importMonth(userId, month);
	}
}
