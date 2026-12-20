package com.rebalance.service.transaction;

import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.dto.response.transaction.TransactionImportResponse;
import com.rebalance.integration.pseudobank.PseudobankClient;
import com.rebalance.integration.pseudobank.PseudobankStatement;
import com.rebalance.repository.transaction.PseudobankAccountRepository;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Привязывает счета и сохраняет проверенный пакет в одной транзакции. */
@Service
public class PseudobankImportWriter {

	private final PseudobankAccountRepository accounts;
	private final BankImportService bankImportService;

	/** Подключает репозиторий счетов и запись операций без дублей. */
	public PseudobankImportWriter(PseudobankAccountRepository accounts, BankImportService bankImportService) {
		this.accounts = accounts;
		this.bankImportService = bankImportService;
	}

	/** Сохраняет счета и операции после получения всех выписок. */
	@Transactional
	public TransactionImportResponse save(
			int userId,
			String ownerId,
			Map<String, String> currencies,
			List<PseudobankStatement> rows,
			int rejected,
			YearMonth month) {
		if (!accounts.lockOwner(userId, ownerId)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Привязка к псевдобанку отсутствует");
		}
		Map<String, Integer> localIds = new HashMap<>();
		for (String externalId : currencies.keySet().stream().sorted().toList()) {
			int localId = accounts.findOrCreate(userId, externalId, currencies.get(externalId))
					.orElseThrow(PseudobankClient::unreadableResponse);
			localIds.put(externalId, localId);
		}
		var operations = rows.stream()
				.map(row -> new BankOperation(
						row.id(),
						row.amount(),
						row.type(),
						row.date(),
						localIds.get(row.debitAccount()),
						localIds.get(row.creditAccount()),
						row.merchant(),
						row.mcc(),
						row.description()))
				.toList();
		var result = bankImportService.importOperations(userId, operations, month);
		return new TransactionImportResponse(result.importedCount(), result.skippedCount(), rejected);
	}
}
