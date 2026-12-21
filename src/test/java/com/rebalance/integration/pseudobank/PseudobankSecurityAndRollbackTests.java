package com.rebalance.integration.pseudobank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Проверяет настоящий JWT и откат импорта за пределами тестовой транзакции. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PseudobankSecurityAndRollbackTests {

	private static final HttpServer SERVER = startServer();
	private static volatile boolean failWrite;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private JwtEncoder encoder;

	private int userId;

	@DynamicPropertySource
	static void bankUrl(DynamicPropertyRegistry registry) {
		registry.add(
				"pseudobank.base-url",
				() -> "http://127.0.0.1:" + SERVER.getAddress().getPort());
	}

	@AfterAll
	static void stopServer() {
		SERVER.stop(0);
	}

	@BeforeEach
	void createUser() {
		failWrite = false;
		userId = jdbc.sql("INSERT INTO \"user\" (email, password_hash) VALUES (:email, 'unused') RETURNING user_id")
				.param("email", UUID.randomUUID() + "@example.com")
				.query(Integer.class)
				.single();
		jdbc.sql("INSERT INTO pseudobank_owner_link (user_id, owner_id) VALUES (:userId, 'security-owner')")
				.param("userId", userId)
				.update();
	}

	@AfterEach
	void deleteUser() {
		jdbc.sql("DELETE FROM \"user\" WHERE user_id = :userId")
				.param("userId", userId)
				.update();
	}

	/** Проверяет отказ без токена и успешный импорт с настоящим подписанным JWT. */
	@Test
	void importsWithJwtAndRejectsAnonymousRequests() throws Exception {
		mvc.perform(post("/transactions/import").param("month", "2026-11")).andExpect(status().isUnauthorized());
		mvc.perform(post("/transactions/import")
						.param("month", "2026-11")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(1));
		assertThat(count("transaction")).isEqualTo(1);
		assertThat(count("bank_account")).isEqualTo(1);
	}

	/** Ошибка второй операции откатывает вставленные ранее счёт и операцию. */
	@Test
	void rollsBackAccountsAndOperationsAfterWriteFailure() throws Exception {
		failWrite = true;
		jdbc.sql(
						"ALTER TABLE transaction ADD CONSTRAINT test_reject_write CHECK (external_transaction_id <> 'z-invalid')")
				.update();
		try {
			mvc.perform(post("/transactions/import")
							.param("month", "2026-11")
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + token()))
					.andExpect(status().isInternalServerError());
			assertThat(count("transaction")).isZero();
			assertThat(count("bank_account")).isZero();
		} finally {
			jdbc.sql("ALTER TABLE transaction DROP CONSTRAINT test_reject_write")
					.update();
		}
	}

	private String token() {
		Instant now = Instant.now();
		return encoder.encode(JwtEncoderParameters.from(
						JwsHeader.with(MacAlgorithm.HS256).build(),
						JwtClaimsSet.builder()
								.issuer("rebalance")
								.subject(Integer.toString(userId))
								.issuedAt(now)
								.expiresAt(now.plusSeconds(300))
								.build()))
				.getTokenValue();
	}

	private long count(String table) {
		return jdbc.sql("SELECT count(*) FROM " + table + " WHERE user_id = :userId")
				.param("userId", userId)
				.query(Long.class)
				.single();
	}

	private static HttpServer startServer() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			server.createContext("/", exchange -> {
				try (exchange) {
					String response = exchange.getRequestURI().getPath().equals("/accounts")
							? "[{\"id\":\"acc\",\"ownerId\":\"security-owner\",\"currency\":\"RUB\"}]"
							: statements();
					byte[] body = response.getBytes(StandardCharsets.UTF_8);
					exchange.getResponseHeaders().set(HttpHeaders.CONTENT_TYPE, "application/json");
					exchange.sendResponseHeaders(200, body.length);
					exchange.getResponseBody().write(body);
				}
			});
			server.start();
			return server;
		} catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	private static String statements() {
		String valid = """
				{"id":"a-valid","accountId":"acc","amount":"10.00","currency":"RUB","occurredAt":"2026-11-10T12:00:00+04:00","type":"PURCHASE"}
				""";
		String invalid = """
				{"id":"z-invalid","accountId":"acc","amount":"10.00","currency":"RUB","occurredAt":"2026-11-10T12:00:00+04:00","type":"PURCHASE","description":"valid payload"}
				""";
		return failWrite ? "[" + valid + "," + invalid + "]" : "[" + valid + "]";
	}
}
