package com.rebalance.service.transaction;

import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.domain.transaction.TransactionDates;
import com.rebalance.repository.transaction.BankOperationRepository;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Сохраняет пакет уже полученных и нормализованных банковских операций. */
@Service
public class BankImportService {

	private final BankOperationRepository operationRepository;
	private final ZoneId operationsZone;

	/** Создаёт сервис сохранения банковских операций. */
	public BankImportService(
			BankOperationRepository operationRepository, @Value("${transactions.time-zone}") ZoneId operationsZone) {
		this.operationRepository = operationRepository;
		this.operationsZone = operationsZone;
	}

	/**
	 * Сохраняет новые операции пользователя и подсчитывает повторы, включая дубли внутри пакета.
	 * Одинаковый порядок записи ключей в разных пакетах снижает риск взаимных блокировок.
	 */
	@Transactional
	public Result importOperations(int userId, List<BankOperation> operations) {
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

		int imported = 0;
		for (BankOperation operation : ordered) {
			imported += operationRepository.insertIfAbsent(
					userId, operation, TransactionDates.monthOf(operation.date(), operationsZone));
		}
		return new Result(imported, ordered.size() - imported);
	}

	/** Число сохранённых операций и пропущенных повторов. */
	public record Result(int importedCount, int skippedCount) {}
}
