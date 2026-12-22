package com.rebalance.integration.notification;

import com.rebalance.dto.response.notification.NotificationResponse;
import com.rebalance.service.notification.NotificationPushSender;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Необязательный HTTP-адаптер к сервису доставки push. */
@Component
@ConditionalOnProperty(name = "notifications.push.enabled", havingValue = "true")
public class WebhookPushSender implements NotificationPushSender {

	private final RestClient client;
	private final URI url;
	private final String token;

	public WebhookPushSender(
			@Value("${notifications.push.url}") URI url, @Value("${notifications.push.token}") String token) {
		if (!("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))
				|| url.getHost() == null
				|| url.getUserInfo() != null
				|| url.getFragment() != null
				|| token.isBlank()) {
			throw new IllegalArgumentException("Для push нужны корректный HTTP(S) URL и токен");
		}
		this.url = url;
		this.token = token;
		var factory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
		factory.setReadTimeout(Duration.ofSeconds(3));
		this.client = RestClient.builder().requestFactory(factory).build();
	}

	@Override
	public void send(int userId, NotificationResponse notification) {
		try {
			var response = client.post()
					.uri(url)
					.headers(headers -> headers.setBearerAuth(token))
					.header("Idempotency-Key", "rebalance-notification-" + notification.notificationId())
					.contentType(MediaType.APPLICATION_JSON)
					.body(new PushRequest(userId, notification.notificationId(), notification.message()))
					.retrieve()
					.toBodilessEntity();
			if (!response.getStatusCode().is2xxSuccessful()) {
				throw new IllegalStateException("Сервис доставки не принял уведомление: HTTP "
						+ response.getStatusCode().value());
			}
		} catch (RestClientResponseException exception) {
			throw safeException(
					"Сервис доставки вернул HTTP " + exception.getStatusCode().value(), exception);
		} catch (RestClientException exception) {
			throw safeException(
					"Ошибка HTTP-клиента push: " + exception.getClass().getSimpleName(), exception);
		}
	}

	/** Сохраняет стек, но исключает URL, ответ провайдера и возможные секреты из сообщения. */
	private static RestClientException safeException(String message, RestClientException original) {
		RestClientException exception = new RestClientException(message);
		exception.setStackTrace(original.getStackTrace());
		return exception;
	}

	/** Сервис доставки сопоставляет userId с зарегистрированными устройствами пользователя. */
	public record PushRequest(int userId, int notificationId, String message) {}
}
