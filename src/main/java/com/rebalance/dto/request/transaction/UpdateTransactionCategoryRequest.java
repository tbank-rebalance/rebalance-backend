package com.rebalance.dto.request.transaction;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Категория, которую пользователь выбирает для операции. */
public record UpdateTransactionCategoryRequest(
		@Schema(description = "Идентификатор новой категории", example = "7") @NotNull @Positive
		Integer categoryId) {}
