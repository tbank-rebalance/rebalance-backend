package com.rebalance.dto.response.transaction;

import com.rebalance.dto.request.transaction.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Операция, доступная пользователю для просмотра. */
public record TransactionResponse(
		int transactionId,
		LocalDateTime transactionDate,
		BigDecimal amount,
		TransactionType type,

		@Schema(description = "Категория операции, если определена")
		Integer categoryId,

		String description) {}
