package com.rebalance.service.transaction;

import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.dto.request.transaction.ClassificationRuleRequest;
import com.rebalance.dto.response.transaction.ClassificationRuleResponse;
import com.rebalance.repository.transaction.ClassificationRuleRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Сервис управления правилами автоматической классификации. */
@Service
@Transactional(readOnly = true)
public class ClassificationRuleService {

	private static final String BUDGET_NOT_FOUND = "Бюджет не найден";

	private static final String CATEGORY_NOT_FOUND = "Категория не найдена";

	private static final String RULE_NOT_FOUND = "Правило классификации не найдено";

	private final ClassificationRuleRepository ruleRepository;

	public ClassificationRuleService(ClassificationRuleRepository ruleRepository) {
		this.ruleRepository = ruleRepository;
	}

	/** Возвращает все правила бюджета пользователя. */
	public List<ClassificationRuleResponse> getRules(int userId, int budgetId) {

		if (!ruleRepository.existsOwnedBudget(userId, budgetId)) {
			throw new ResourceNotFoundException(BUDGET_NOT_FOUND);
		}

		return ruleRepository.findAllRules(userId, budgetId);
	}

	/** Создаёт правило автоматической классификации. */
	@Transactional
	public ClassificationRuleResponse createRule(int userId, int budgetId, ClassificationRuleRequest request) {

		lockBudget(userId, budgetId);

		return ruleRepository
				.createRule(userId, budgetId, request)
				.orElseThrow(() -> new ResourceNotFoundException(CATEGORY_NOT_FOUND));
	}

	/** Изменяет существующее правило классификации. */
	@Transactional
	public ClassificationRuleResponse updateRule(
			int userId, int budgetId, int ruleId, ClassificationRuleRequest request) {

		lockBudget(userId, budgetId);

		return ruleRepository
				.updateRule(userId, budgetId, ruleId, request)
				.orElseThrow(() -> new ResourceNotFoundException("Правило или категория не найдены"));
	}

	/** Удаляет правило классификации. */
	@Transactional
	public void deleteRule(int userId, int budgetId, int ruleId) {

		lockBudget(userId, budgetId);

		if (ruleRepository.deleteRule(userId, budgetId, ruleId) == 0) {
			throw new ResourceNotFoundException(RULE_NOT_FOUND);
		}
	}

	/** Проверяет принадлежность бюджета и блокирует его перед изменением правил. */
	private void lockBudget(int userId, int budgetId) {
		if (!ruleRepository.lockOwnedBudget(userId, budgetId)) {
			throw new ResourceNotFoundException(BUDGET_NOT_FOUND);
		}
	}
}
