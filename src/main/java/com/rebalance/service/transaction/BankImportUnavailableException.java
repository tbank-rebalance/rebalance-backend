package com.rebalance.service.transaction;

import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Банковский импорт недоступен, запрос можно повторить позже. */
public final class BankImportUnavailableException extends ResponseStatusException {

	/** Рекомендуемая задержка повтора в секундах. */
	public static final String RETRY_AFTER_SECONDS = "60";

	private static final Pattern DELAY = Pattern.compile("[0-9]{1,9}");
	private final String retryAfter;

	/** Создаёт ошибку с общим сообщением для клиента. */
	public BankImportUnavailableException() {
		this(null);
	}

	/** Использует задержку псевдобанка, если она задана числом секунд. */
	public BankImportUnavailableException(String retryAfter) {
		super(HttpStatus.SERVICE_UNAVAILABLE, "Банковский сервис временно недоступен");
		this.retryAfter = retryAfter != null && DELAY.matcher(retryAfter).matches() ? retryAfter : RETRY_AFTER_SECONDS;
	}

	/** Возвращает рекомендуемое время до повторного запроса. */
	@Override
	public HttpHeaders getHeaders() {
		HttpHeaders headers = new HttpHeaders();
		headers.set(HttpHeaders.RETRY_AFTER, retryAfter);
		return headers;
	}
}
