package com.rebalance.controller.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Проверяет HTTP-контракт профиля и сохранение данных в PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
@Sql(statements = """
		INSERT INTO "user" (user_id, email, password_hash, first_name, last_name, avatar_url) VALUES
			(201, 'owner@example.com', 'owner-hash', 'Иван', 'Иванов', NULL),
			(202, 'other@example.com', 'other-hash', 'Мария', 'Петрова', NULL);
		""")
class UserProfileApiTests {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcClient jdbcClient;

	/** Профиль определяется подтверждённым ID и не выдаёт учётные секреты. */
	@Test
	void returnsOwnProfileWithoutCredentials() throws Exception {
		mvc.perform(get("/users/me").principal(() -> "201").param("userId", "202"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(201))
				.andExpect(jsonPath("$.email").value("owner@example.com"))
				.andExpect(jsonPath("$.firstName").value("Иван"))
				.andExpect(jsonPath("$.lastName").value("Иванов"))
				.andExpect(jsonPath("$.avatarUrl").value(nullValue()))
				.andExpect(jsonPath("$.password").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.passwordHash").doesNotHaveJsonPath());
	}

	/** Сохраняет своё имя и ссылку на фото, оставляя вторую запись и учётные данные прежними. */
	@Test
	void updatesAndClearsOwnAvatar() throws Exception {
		mvc.perform(update("""
				{"firstName":"Анна","lastName":"Смирнова","avatarUrl":"https://example.com/photo.png"}
				""").param("userId", "202"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(201))
				.andExpect(jsonPath("$.passwordHash").doesNotHaveJsonPath());

		mvc.perform(get("/users/me").principal(() -> "201"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.firstName").value("Анна"))
				.andExpect(jsonPath("$.lastName").value("Смирнова"))
				.andExpect(jsonPath("$.avatarUrl").value("https://example.com/photo.png"))
				.andExpect(jsonPath("$.email").value("owner@example.com"));
		mvc.perform(get("/users/me").principal(() -> "202"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.firstName").value("Мария"));
		assertThat(jdbcClient.sql("""
				SELECT password_hash FROM "user" WHERE user_id = 201
				""").query(String.class).single()).isEqualTo("owner-hash");

		mvc.perform(update("""
				{"firstName":"Анна","lastName":"Смирнова"}
				"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.avatarUrl").value(nullValue()));
		mvc.perform(get("/users/me").principal(() -> "201"))
				.andExpect(jsonPath("$.avatarUrl").value(nullValue()));
	}

	/** Отклоняет запросы без пользователя и ошибки валидации запроса. */
	@Test
	void requiresAuthenticationAndValidInput() throws Exception {
		mvc.perform(get("/users/me")).andExpect(status().isUnauthorized());
		mvc.perform(get("/users/me").principal(() -> "999")).andExpect(status().isUnauthorized());
		mvc.perform(put("/users/me")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"firstName\":\"Иван\",\"lastName\":\"Иванов\"}"))
				.andExpect(status().isUnauthorized());
		mvc.perform(update("{\"firstName\":\"Иван\",\"lastName\":\"Иванов\"}").principal(() -> "999"))
				.andExpect(status().isUnauthorized());
		mvc.perform(update("{\"lastName\":\"Иванов\"}")).andExpect(status().isBadRequest());
		mvc.perform(update("{\"firstName\":\"Иван\",\"lastName\":\"Иванов\",\"avatarUrl\":\"file:///tmp/photo.png\"}"))
				.andExpect(status().isBadRequest());
	}

	/** Проверяет, что OpenAPI показывает оба маршрута и схему JWT. */
	@Test
	void documentsProfileOperations() throws Exception {
		mvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme")
						.value("bearer"))
				.andExpect(jsonPath("$.paths['/users/me'].get.security[0].bearerAuth")
						.exists())
				.andExpect(jsonPath("$.paths['/users/me'].put.responses['400']").exists());
	}

	/** Строит запрос обновления от владельца тестового профиля. */
	private static MockHttpServletRequestBuilder update(String json) {
		return put("/users/me")
				.principal(() -> "201")
				.contentType(MediaType.APPLICATION_JSON)
				.content(json);
	}
}
