package com.rebalance.service.transaction;

import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.domain.transaction.ClassificationRule;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Сервис автоматического определения категории банковской операции */
@Service
public class TransactionClassificationService {

	/** Определяет категорию операции по правилам бюджета */
	public Optional<Integer> classify(BankOperation operation, List<ClassificationRule> rules) {

		if (operation.type() == BankOperation.Type.TRANSFER || operation.type() == BankOperation.Type.TOP_UP) {
			return Optional.empty();
		}

		List<ClassificationRule> matchingRules = rules.stream()
				.filter(rule -> matches(operation, rule))
				.sorted(Comparator.comparingInt(ClassificationRule::priority))
				.toList();

		if (matchingRules.isEmpty()) {
			return Optional.empty();
		}

		ClassificationRule bestRule = matchingRules.getFirst();

		boolean ambiguous = matchingRules.stream()
				.filter(rule -> rule.priority() == bestRule.priority())
				.anyMatch(rule -> rule.categoryId() != bestRule.categoryId());

		if (ambiguous) {
			return Optional.empty();
		}

		return Optional.of(bestRule.categoryId());
	}

	/** Проверяет соответствие операции всем заданным условиям правила */
	private boolean matches(BankOperation operation, ClassificationRule rule) {

		if (rule.mcc() != null && !rule.mcc().equals(operation.mcc())) {
			return false;
		}

		if (rule.merchantPattern() != null && !contains(operation.merchant(), rule.merchantPattern())) {
			return false;
		}

		if (rule.keywordPattern() != null
				&& !contains(operation.description(), rule.keywordPattern())
				&& !contains(operation.merchant(), rule.keywordPattern())) {
			return false;
		}

		return rule.mcc() != null || rule.merchantPattern() != null || rule.keywordPattern() != null;
	}

	/** Проверяет наличие строки без учета регистра */
	private boolean contains(String value, String pattern) {
		if (value == null || pattern == null || pattern.isBlank()) {
			return false;
		}

		return value.toLowerCase(Locale.ROOT).contains(pattern.strip().toLowerCase(Locale.ROOT));
	}
}
