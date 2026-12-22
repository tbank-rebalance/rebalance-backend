package com.rebalance.dto.response.transaction;

/** Информация о правиле автоматической классификации. */
public record ClassificationRuleResponse(
		Integer ruleId,
		Integer budgetId,
		Integer categoryId,
		String merchantPattern,
		String mcc,
		String keywordPattern,
		Integer priority,
		boolean active) {}
