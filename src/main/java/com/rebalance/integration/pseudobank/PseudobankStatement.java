package com.rebalance.integration.pseudobank;

import com.rebalance.domain.transaction.BankOperation;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.Map;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/** Проверенные данные одной операции до привязки к локальным счетам. */
public record PseudobankStatement(
		String id,
		BigDecimal amount,
		BankOperation.Type type,
		LocalDateTime date,
		String debitAccount,
		String creditAccount,
		String merchant,
		String mcc,
		String description) {

	private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,255}");
	private static final Pattern AMOUNT = Pattern.compile("(0|[1-9][0-9]{0,9})\\.[0-9]{2}");
	private static final Pattern MCC = Pattern.compile("[0-9]{4}");

	/** Проверяет выписку с учётом счёта запроса и состава счетов владельца. */
	public static PseudobankStatement from(
			JsonNode row, String accountId, Map<String, String> accounts, YearMonth month, ZoneId bankZone) {
		String id = externalId(text(row, "id"));
		String currency = currency(text(row, "currency"));
		if (!externalId(text(row, "accountId")).equals(accountId) || !currency.equals(accounts.get(accountId))) {
			throw new IllegalArgumentException("Операция не соответствует выписке счёта");
		}
		String rawAmount = text(row, "amount");
		if (!AMOUNT.matcher(rawAmount).matches()) {
			throw new IllegalArgumentException("Недопустимый формат суммы");
		}
		BigDecimal amount = new BigDecimal(rawAmount);
		if (amount.signum() <= 0) {
			throw new IllegalArgumentException("Сумма должна быть положительной");
		}

		BankOperation.Type type = BankOperation.Type.valueOf(text(row, "type"));
		String debit = null;
		String credit = null;
		switch (type) {
			case PURCHASE -> debit = accountId;
			case REFUND, TOP_UP -> credit = accountId;
			case TRANSFER -> {
				debit = externalId(text(row, "sourceAccountId"));
				credit = externalId(text(row, "destinationAccountId"));
				if (debit.equals(credit)
						|| (!accountId.equals(debit) && !accountId.equals(credit))
						|| !currency.equals(accounts.get(debit))
						|| !currency.equals(accounts.get(credit))) {
					throw new IllegalArgumentException("Недопустимые счета перевода");
				}
			}
		}

		String merchant = optionalText(row, "merchant");
		String mcc = optionalText(row, "mcc");
		if ((merchant != null && merchant.length() > 255)
				|| (mcc != null && !MCC.matcher(mcc).matches())) {
			throw new IllegalArgumentException("Недопустимые данные продавца");
		}
		var date = OffsetDateTime.parse(text(row, "occurredAt"));
		var instant = date.toInstant();
		if (instant.isBefore(month.atDay(1).atStartOfDay(bankZone).toInstant())
				|| !instant.isBefore(
						month.plusMonths(1).atDay(1).atStartOfDay(bankZone).toInstant())) {
			throw new OutsideStatementPeriodException();
		}
		return new PseudobankStatement(
				id,
				amount,
				type,
				LocalDateTime.ofInstant(date.toInstant(), ZoneOffset.UTC),
				debit,
				credit,
				merchant,
				mcc,
				optionalText(row, "description"));
	}

	/** Признак операции за пределами запрошенной выписки. */
	public static final class OutsideStatementPeriodException extends IllegalArgumentException {
		public OutsideStatementPeriodException() {
			super("Операция находится вне запрошенного периода");
		}
	}

	/** Возвращает обязательное строковое поле банковского ответа. */
	public static String text(JsonNode row, String field) {
		String result = optionalText(row, field);
		if (result == null || result.isBlank()) {
			throw new IllegalArgumentException("Не заполнено поле " + field);
		}
		return result;
	}

	/** Проверяет формат внешнего идентификатора. */
	public static String externalId(String id) {
		if (!ID.matcher(id).matches()) {
			throw new IllegalArgumentException("Недопустимый внешний идентификатор");
		}
		return id;
	}

	/** Проверяет код валюты по справочнику ISO 4217. */
	public static String currency(String code) {
		return Currency.getInstance(code).getCurrencyCode();
	}

	/** Читает необязательную строку без преобразования чисел и объектов. */
	private static String optionalText(JsonNode row, String field) {
		JsonNode value = row.get(field);
		if (value == null || value.isNull()) {
			return null;
		}
		if (!value.isString()) {
			throw new IllegalArgumentException("Ожидалась строка " + field);
		}
		String text = value.stringValue();
		if (text.indexOf('\0') >= 0) {
			throw new IllegalArgumentException("Строковое поле содержит недопустимый символ");
		}
		return text;
	}
}
