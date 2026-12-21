package com.rebalance.domain.transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Нормализованная банковская операция для записи в БД.
 *
 * @param externalId стабильный идентификатор операции, уникальный в пределах пользователя у источника
 * @param amount сумма операции
 * @param type тип операции
 * @param date дата и время операции в UTC
 * @param sourceAccountId локальный идентификатор счёта списания, если он определён
 * @param destinationAccountId локальный идентификатор счёта зачисления, если он определён
 * @param merchant название продавца, если оно известно
 * @param mcc код категории продавца, если он известен
 * @param description описание операции
 */
public record BankOperation(
		String externalId,
		BigDecimal amount,
		Type type,
		LocalDateTime date,
		Integer sourceAccountId,
		Integer destinationAccountId,
		String merchant,
		String mcc,
		String description) {

	/** Проверяет обязательные поля, в том числе наличие ключа для идемпотентной записи. */
	public BankOperation {
		if (!isExternalIdValid(externalId)) {
			throw new IllegalArgumentException("Для банковской операции нужен внешний идентификатор до 255 символов");
		}
		Objects.requireNonNull(amount, "amount");
		Objects.requireNonNull(type, "type");
		Objects.requireNonNull(date, "date");
		if (!areAccountsValid(type, sourceAccountId, destinationAccountId)) {
			throw new IllegalArgumentException("Счета операции не соответствуют её типу");
		}
	}

	/** Проверяет соответствие счетов типу операции. */
	private static boolean areAccountsValid(Type type, Integer sourceAccountId, Integer destinationAccountId) {
		return switch (type) {
			case PURCHASE -> sourceAccountId != null && destinationAccountId == null;
			case REFUND, TOP_UP -> sourceAccountId == null && destinationAccountId != null;
			case TRANSFER ->
				sourceAccountId != null
						&& destinationAccountId != null
						&& !sourceAccountId.equals(destinationAccountId);
		};
	}

	/** Проверяет, что внешний идентификатор задан и укладывается в ограничение БД. */
	private static boolean isExternalIdValid(String externalId) {
		return externalId != null && !externalId.isBlank() && externalId.length() <= 255;
	}

	/** Тип банковской операции, соответствующий значению из справочника БД. */
	public enum Type {
		PURCHASE,
		REFUND,
		TRANSFER,
		TOP_UP
	}
}
