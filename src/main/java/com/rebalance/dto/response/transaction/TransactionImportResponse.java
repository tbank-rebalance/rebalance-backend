package com.rebalance.dto.response.transaction;

/** Число добавленных операций, пропущенных дублей и некорректных записей. */
public record TransactionImportResponse(int importedCount, int skippedCount, int rejectedCount) {}
