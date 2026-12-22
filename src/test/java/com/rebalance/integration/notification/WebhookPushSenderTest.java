package com.rebalance.integration.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rebalance.dto.response.notification.NotificationResponse;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

class WebhookPushSenderTest {

	@Test
	void sendsAuthenticatedRequestAndReportsDeliveryFailure() throws Exception {
		var authorization = new AtomicReference<String>();
		var body = new AtomicReference<String>();
		var status = new AtomicInteger(204);
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
		server.createContext("/push", exchange -> {
			try (exchange) {
				authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
				body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
				exchange.sendResponseHeaders(status.get(), -1);
			}
		});
		server.start();
		try {
			var sender = new WebhookPushSender(
					URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/push"), "test-token");
			var notification = new NotificationResponse(
					1, 2, 3, 80, "Достигнут лимит", false, LocalDateTime.of(2026, 12, 1, 0, 0), null);
			sender.send(42, notification);
			assertThat(authorization.get()).isEqualTo("Bearer test-token");
			assertThat(body.get()).contains("\"userId\":42", "\"notificationId\":1", "Достигнут лимит");
			status.set(503);
			assertThatThrownBy(() -> sender.send(42, notification)).isInstanceOf(RestClientException.class);
		} finally {
			server.stop(0);
		}
	}
}
