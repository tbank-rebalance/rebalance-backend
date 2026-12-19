package com.rebalance.service.transaction;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Банковский импорт недоступен, запрос можно повторить позже. */
public final class BankImportUnavailableException extends ResponseStatusException {

	/** Рекомендуемая задержка повтора в секундах. */
	public static final String RETRY_AFTER_SECONDS = "60";

	/** Создаёт ошибку с общим сообщением для клиента. */
	public BankImportUnavailableException() {
		super(HttpStatus.SERVICE_UNAVAILABLE, "Банковский сервис временно недоступен");
	}

	/** Возвращает рекомендуемое время до повторного запроса. */
	@Override
	public HttpHeaders getHeaders() {
		HttpHeaders headers = new HttpHeaders();
		headers.set(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS);
		return headers;
	}
}
