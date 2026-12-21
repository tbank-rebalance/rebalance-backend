package com.rebalance.service.transaction;

import com.rebalance.dto.response.transaction.TransactionImportResponse;
import com.rebalance.integration.pseudobank.PseudobankClient;
import com.rebalance.integration.pseudobank.PseudobankStatement;
import com.rebalance.repository.transaction.PseudobankAccountRepository;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

/** Получает и проверяет выписки счетов авторизованного пользователя. */
@Service
public class PseudobankImportService {

	private static final Logger LOGGER = LoggerFactory.getLogger(PseudobankImportService.class);

	private final PseudobankClient client;
	private final PseudobankAccountRepository accounts;
	private final PseudobankImportWriter writer;
	private final ZoneId bankZone;

	/** Подключает HTTP-клиент, привязки владельцев и сохранение импорта. */
	public PseudobankImportService(
			PseudobankClient client,
			PseudobankAccountRepository accounts,
			PseudobankImportWriter writer,
			@Value("${pseudobank.time-zone}") ZoneId bankZone) {
		this.client = client;
		this.accounts = accounts;
		this.writer = writer;
		this.bankZone = bankZone;
	}

	/** Импортирует данные по выбранному месяцу и отдельно подсчитывает некорректные записи. */
	public TransactionImportResponse importMonth(int userId, YearMonth month) {
		if (month.getYear() < 0 || month.getYear() > 9999) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Месяц должен быть в формате YYYY-MM");
		}
		String ownerId = accounts.findOwner(userId)
				.orElseThrow(
						() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Привязка к псевдобанку отсутствует"));
		Map<String, String> currencies = selectAccounts(ownerId, client.accounts());
		List<PseudobankStatement> statements = new ArrayList<>();
		int rejected = 0;
		int outsidePeriod = 0;
		int invalidDate = 0;
		int invalidFields = 0;
		for (String accountId : currencies.keySet()) {
			for (JsonNode row : client.transactions(accountId, month)) {
				try {
					statements.add(PseudobankStatement.from(row, accountId, currencies, month, bankZone));
				} catch (PseudobankStatement.OutsideStatementPeriodException exception) {
					rejected++;
					outsidePeriod++;
				} catch (DateTimeParseException exception) {
					rejected++;
					invalidDate++;
				} catch (IllegalArgumentException exception) {
					rejected++;
					invalidFields++;
				}
			}
		}
		if (rejected != 0) {
			LOGGER.warn(
					"Отклонены строки псевдобанка: всего={}, вне периода={}, неверная дата={}, неверные поля={}",
					rejected,
					outsidePeriod,
					invalidDate,
					invalidFields);
		}
		if (statements.isEmpty() && rejected != 0) {
			throw PseudobankClient.unreadableResponse();
		}
		return writer.save(userId, ownerId, currencies, statements, rejected, month);
	}

	/** Отбирает счета привязанного владельца по каталогу псевдобанка. */
	private static Map<String, String> selectAccounts(String ownerId, List<JsonNode> rows) {
		Map<String, String> result = new TreeMap<>();
		try {
			for (JsonNode row : rows) {
				if (ownerId.equals(PseudobankStatement.text(row, "ownerId"))) {
					String id = PseudobankStatement.externalId(PseudobankStatement.text(row, "id"));
					String currency = PseudobankStatement.currency(PseudobankStatement.text(row, "currency"));
					if (result.putIfAbsent(id, currency) != null) {
						throw new IllegalArgumentException("Дублирующийся счёт");
					}
				}
			}
		} catch (IllegalArgumentException exception) {
			throw PseudobankClient.unreadableResponse();
		}
		return result;
	}
}
