package com.rebalance.dto.response.transaction;

/** Количество добавленных операций и пропущенных дубликатов. */
public record TransactionImportResponse(int importedCount, int skippedCount) {}
