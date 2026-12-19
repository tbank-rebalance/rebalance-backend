package com.rebalance.controller.goal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.entity.user.User;
import com.rebalance.repository.user.UserRepository;
import com.rebalance.service.auth.JwtTokenService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Проверяет HTTP-контракт и изоляцию целей на реальной БД с включённой авторизацией. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
class GoalApiTests {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private UserRepository users;

	@Autowired
	private JwtTokenService tokens;

	@Autowired
	private ObjectMapper json;

	@Autowired
	private Clock clock;

	/** Проверяет CRUD, несколько целей и недоступность чужой цели для чтения и записи. */
	@Test
	void managesOnlyOwnGoals() throws Exception {
		String owner = bearerToken();
		String other = bearerToken();
		LocalDate today = LocalDate.now(clock);
		int first = create(owner, "Поездка", today);
		int second = create(owner, "Резерв", today.plusDays(20));

		mvc.perform(get("/goals").header(HttpHeaders.AUTHORIZATION, owner))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].goalId").value(second))
				.andExpect(jsonPath("$[1].goalId").value(first));
		mvc.perform(get("/goals").header(HttpHeaders.AUTHORIZATION, other))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/goals/{goalId}", first).header(HttpHeaders.AUTHORIZATION, other))
				.andExpect(status().isNotFound());
		mvc.perform(save(put("/goals/{goalId}", first), other, "Чужая цель", "1.00", today))
				.andExpect(status().isNotFound());
		mvc.perform(delete("/goals/{goalId}", first).header(HttpHeaders.AUTHORIZATION, other))
				.andExpect(status().isNotFound());
		mvc.perform(get("/goals/{goalId}", first).header(HttpHeaders.AUTHORIZATION, owner))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Поездка"));

		mvc.perform(save(put("/goals/{goalId}", first), owner, "Отпуск", "3500.50", today.plusDays(30)))
				.andExpect(status().isOk());
		mvc.perform(get("/goals/{goalId}", first).header(HttpHeaders.AUTHORIZATION, owner))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Отпуск"))
				.andExpect(jsonPath("$.targetAmount").value(3500.50))
				.andExpect(jsonPath("$.deadline").value(today.plusDays(30).toString()));
		mvc.perform(delete("/goals/{goalId}", first).header(HttpHeaders.AUTHORIZATION, owner))
				.andExpect(status().isNoContent());
		mvc.perform(get("/goals/{goalId}", first).header(HttpHeaders.AUTHORIZATION, owner))
				.andExpect(status().isNotFound());
	}

	/** Отклоняет неавторизованные запросы и не сохраняет некорректные параметры. */
	@Test
	void rejectsInvalidParametersAndAnonymousAccess() throws Exception {
		String owner = bearerToken();
		LocalDate today = LocalDate.now(clock);
		mvc.perform(get("/goals")).andExpect(status().isUnauthorized());
		mvc.perform(save(post("/goals"), owner, "Цель", "0", today)).andExpect(status().isBadRequest());
		mvc.perform(save(post("/goals"), owner, "Цель", "-1.00", today)).andExpect(status().isBadRequest());
		mvc.perform(save(post("/goals"), owner, "Цель", "0.001", today)).andExpect(status().isBadRequest());
		mvc.perform(save(post("/goals"), owner, "Цель", "1.00", today.minusDays(1)))
				.andExpect(status().isBadRequest());
		mvc.perform(save(post("/goals"), owner, "  ", "1.00", today)).andExpect(status().isBadRequest());
		mvc.perform(get("/goals").header(HttpHeaders.AUTHORIZATION, owner))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));

		int goalId = create(owner, "Резерв", today);
		mvc.perform(save(put("/goals/{goalId}", goalId), owner, "Резерв", "1.00", today.minusDays(1)))
				.andExpect(status().isBadRequest());
	}

	/** Создаёт цель через API и проверяет её начальное состояние. */
	private int create(String token, String title, LocalDate deadline) throws Exception {
		var result = mvc.perform(save(post("/goals"), token, title, "2000.00", deadline))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.currentAmount").value(0))
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andReturn();
		return json.readTree(result.getResponse().getContentAsString())
				.get("goalId")
				.asInt();
	}

	/** Создаёт тестового пользователя и выдаёт токен штатным сервисом. */
	private String bearerToken() {
		User user = users.saveAndFlush(new User(UUID.randomUUID() + "@example.com", "test-hash", "Иван", "Иванов"));
		return "Bearer " + tokens.issue(user);
	}

	/** Добавляет токен и параметры цели к запросу. */
	private static MockHttpServletRequestBuilder save(
			MockHttpServletRequestBuilder request, String token, String title, String amount, LocalDate deadline) {
		return request.header(HttpHeaders.AUTHORIZATION, token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"title":"%s","targetAmount":%s,"deadline":"%s"}
						""".formatted(title, amount, deadline));
	}
}
