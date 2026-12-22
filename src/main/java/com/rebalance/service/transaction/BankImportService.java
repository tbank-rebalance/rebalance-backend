package com.rebalance.service.transaction;

import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.domain.transaction.ClassificationRule;
import com.rebalance.repository.transaction.BankOperationRepository;
import com.rebalance.repository.transaction.ClassificationRuleRepository;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Сервис сохранения и классификации банковских операций. */
@Service
public class BankImportService {

	private final BankOperationRepository operationRepository;
	private final ClassificationRuleRepository ruleRepository;
	private final TransactionClassificationService classificationService;

	/** Создаёт сервис сохранения банковских операций. */
	public BankImportService(
			BankOperationRepository operationRepository,
			ClassificationRuleRepository ruleRepository,
			TransactionClassificationService classificationService) {

		this.operationRepository = operationRepository;
		this.ruleRepository = ruleRepository;
		this.classificationService = classificationService;
	}

	/**
	 * Сохраняет новые операции пользователя и подсчитывает повторы,
	 * включая дубли внутри пакета.
	 */
	@Transactional
	public Result importOperations(int userId, List<BankOperation> operations) {

		return importOperations(userId, operations, null);
	}

	/** Сохраняет и классифицирует операции за выбранный месяц. */
	@Transactional
	public Result importOperations(int userId, List<BankOperation> operations, YearMonth month) {

		if (operations.isEmpty()) {
			return new Result(0, 0);
		}

		List<BankOperation> ordered = operations.stream()
				.sorted(Comparator.comparing(BankOperation::externalId))
				.toList();

		Set<Integer> accountIds = new HashSet<>();

		for (BankOperation operation : ordered) {
			if (operation.sourceAccountId() != null) {
				accountIds.add(operation.sourceAccountId());
			}

			if (operation.destinationAccountId() != null) {
				accountIds.add(operation.destinationAccountId());
			}
		}

		if (!accountIds.isEmpty() && operationRepository.countOwnedAccounts(userId, accountIds) != accountIds.size()) {

			throw new IllegalArgumentException("В пакете есть счёт, недоступный пользователю");
		}

		Integer budgetId = month == null
				? null
				: operationRepository.findAndLockBudget(userId, month).orElse(null);

		List<ClassificationRule> rules =
				budgetId == null ? List.of() : ruleRepository.findActiveRules(userId, budgetId);

		int imported = 0;

		for (BankOperation operation : ordered) {
			Integer categoryId =
					classificationService.classify(operation, rules).orElse(null);

			imported += operationRepository.insertIfAbsent(userId, operation, budgetId, categoryId);
		}

		return new Result(imported, ordered.size() - imported);
	}

	/** Число сохранённых операций и пропущенных повторов. */
	public record Result(int importedCount, int skippedCount) {}
}
