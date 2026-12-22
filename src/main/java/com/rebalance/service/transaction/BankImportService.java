package com.rebalance.service.transaction;

import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.domain.transaction.ClassificationRule;
import com.rebalance.domain.transaction.TransactionDates;
import com.rebalance.repository.transaction.BankOperationRepository;
import com.rebalance.repository.transaction.ClassificationRuleRepository;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Сервис сохранения и классификации банковских операций. */
@Service
public class BankImportService {

	private final BankOperationRepository operationRepository;
	private final ClassificationRuleRepository ruleRepository;
	private final TransactionClassificationService classificationService;
	private final ZoneId operationsZone;

	/** Создаёт сервис сохранения банковских операций. */
	public BankImportService(
			BankOperationRepository operationRepository,
			ClassificationRuleRepository ruleRepository,
			TransactionClassificationService classificationService,
			@Value("${transactions.time-zone}") ZoneId operationsZone) {
		this.operationRepository = operationRepository;
		this.ruleRepository = ruleRepository;
		this.classificationService = classificationService;
		this.operationsZone = operationsZone;
	}

	/**
	 * Сохраняет новые операции пользователя и подсчитывает повторы,
	 * включая дубли внутри пакета.
	 */
	@Transactional
	public Result importOperations(int userId, List<BankOperation> operations) {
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

		// Одна выписка может содержать операции разных календарных месяцев приложения.
		List<YearMonth> months = ordered.stream()
				.map(operation -> TransactionDates.monthOf(operation.date(), operationsZone))
				.distinct()
				.sorted()
				.toList();

		// Все существующие бюджеты блокируются в одинаковом порядке до классификации и записи.
		Map<YearMonth, BudgetClassification> byMonth = new HashMap<>();
		for (YearMonth month : months) {
			Integer budgetId =
					operationRepository.findAndLockBudget(userId, month).orElse(null);
			List<ClassificationRule> rules =
					budgetId == null ? List.of() : ruleRepository.findActiveRules(userId, budgetId);
			byMonth.put(month, new BudgetClassification(budgetId, rules));
		}

		int imported = 0;
		for (BankOperation operation : ordered) {
			YearMonth month = TransactionDates.monthOf(operation.date(), operationsZone);
			BudgetClassification budget = byMonth.get(month);
			Integer categoryId =
					classificationService.classify(operation, budget.rules()).orElse(null);
			imported += operationRepository.insertIfAbsent(userId, operation, budget.budgetId(), categoryId);
		}

		return new Result(imported, ordered.size() - imported);
	}

	/** Бюджет календарного месяца и его правила, прочитанные под блокировкой. */
	private record BudgetClassification(Integer budgetId, List<ClassificationRule> rules) {}

	/** Число сохранённых операций и пропущенных повторов. */
	public record Result(int importedCount, int skippedCount) {}
}
