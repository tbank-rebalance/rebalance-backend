package com.rebalance.domain.transaction;

/** Правило автоматической классификации банковской операции */
public record ClassificationRule(
		int categoryId, String merchantPattern, String mcc, String keywordPattern, int priority) {}
