package com.rebalance.integration.pseudobank;

import com.rebalance.service.transaction.BankImportUnavailableException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

/** Выполняет HTTP-запросы к настроенному источнику банковских данных. */
@Component
public class PseudobankClient {

	private final RestClient restClient;

	/** Настраивает адрес банка и предельное время HTTP-запросов. */
	public PseudobankClient(@Value("${pseudobank.base-url}") URI baseUrl) {
		var httpClient =
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
		var factory = new JdkClientHttpRequestFactory(httpClient);
		factory.setReadTimeout(Duration.ofSeconds(5));
		this.restClient = RestClient.builder()
				.baseUrl(baseUrl.toString())
				.requestFactory(factory)
				.build();
	}

	/** Возвращает записи каталога счетов. */
	public List<JsonNode> accounts() {
		return readArray(restClient.get().uri("/accounts"));
	}

	/** Возвращает записи выписки по внешнему идентификатору счёта. */
	public List<JsonNode> transactions(String accountId, YearMonth month) {
		return readArray(restClient.get().uri("/accounts/{accountId}/transactions?month={month}", accountId, month));
	}

	/** Проверяет форму верхнего уровня и преобразует ошибки HTTP в статусы импортёра. */
	private static List<JsonNode> readArray(RestClient.RequestHeadersSpec<?> request) {
		JsonNode body;
		try {
			body = request.retrieve().body(JsonNode.class);
		} catch (ResourceAccessException exception) {
			throw new BankImportUnavailableException();
		} catch (RestClientResponseException exception) {
			if (exception.getStatusCode().value() == 503) {
				HttpHeaders headers = exception.getResponseHeaders();
				throw new BankImportUnavailableException(
						headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER));
			}
			throw unreadableResponse();
		} catch (RestClientException exception) {
			throw unreadableResponse();
		}
		if (body == null || !body.isArray()) {
			throw unreadableResponse();
		}
		List<JsonNode> entries = new ArrayList<>();
		body.forEach(entries::add);
		return entries;
	}

	/** Формирует безопасный ответ клиенту, если выписку невозможно обработать. */
	public static ResponseStatusException unreadableResponse() {
		return new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Не удалось обработать ответ псевдобанка");
	}
}
