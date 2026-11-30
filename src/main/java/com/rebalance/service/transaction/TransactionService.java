package com.rebalance.service.transaction;

import com.rebalance.dto.request.transaction.TransactionFilter;
import com.rebalance.dto.request.transaction.UpdateTransactionCategoryRequest;
import com.rebalance.dto.response.transaction.TransactionImportResponse;
import com.rebalance.dto.response.transaction.TransactionResponse;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Контракт операций с транзакциями для контроллера и следующих задач. */
@Service
public class TransactionService {

	/** Возвращает операции текущего пользователя с учётом переданных фильтров. */
	public List<TransactionResponse> findTransactions(TransactionFilter filter) {
		throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Получение транзакций пока недоступно");
	}

	/** Меняет категорию доступной пользователю операции. */
	public TransactionResponse updateCategory(int transactionId, UpdateTransactionCategoryRequest request) {
		throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Смена категории транзакции пока недоступна");
	}

	/** Запускает импорт банковских операций текущего пользователя. */
	public TransactionImportResponse importTransactions() {
		throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Импорт транзакций пока недоступен");
	}
}
