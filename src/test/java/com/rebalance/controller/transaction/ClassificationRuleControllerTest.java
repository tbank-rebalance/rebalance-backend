package com.rebalance.controller.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.entity.user.User;
import com.rebalance.repository.transaction.ClassificationRuleRepository;
import com.rebalance.repository.user.UserRepository;
import com.rebalance.service.auth.JwtTokenService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Интеграционные тесты API правил классификации. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
class ClassificationRuleControllerTest {

	private static final String BASE_URL = "/api/budgets/{budgetId}/classification-rules";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcClient jdbcClient;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JwtTokenService jwtTokenService;

	@Autowired
	private ClassificationRuleRepository ruleRepository;

	private User user;
	private User otherUser;

	private int budgetId;
	private int categoryId;

	private int foreignBudgetId;
	private int foreignCategoryId;

	@BeforeEach
	void setUp() {
		user = createUser();
		otherUser = createUser();

		budgetId = createBudget(user.getId(), "2026-12-01");
		categoryId = createCategory(budgetId, "Продукты");

		foreignBudgetId = createBudget(otherUser.getId(), "2026-12-01");
		foreignCategoryId = createCategory(foreignBudgetId, "Транспорт");
	}

	/** Проверяет создание, получение, изменение и удаление правила. */
	@Test
	void managesClassificationRule() throws Exception {
		send(get(BASE_URL, budgetId), user)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));

		sendJson(post(BASE_URL, budgetId), user, request(categoryId))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ruleId").exists())
				.andExpect(jsonPath("$.budgetId").value(budgetId))
				.andExpect(jsonPath("$.categoryId").value(categoryId))
				.andExpect(jsonPath("$.mcc").value("5411"))
				.andExpect(jsonPath("$.priority").value(10))
				.andExpect(jsonPath("$.active").value(true));

		int ruleId = findRuleId(budgetId);

		send(get(BASE_URL, budgetId), user)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].ruleId").value(ruleId));

		sendJson(put(BASE_URL + "/{ruleId}", budgetId, ruleId), user, """
				{
					"categoryId": %d,
					"merchantPattern": "Магнит",
					"priority": 20,
					"active": true
				}
				""".formatted(categoryId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.merchantPattern").value("Магнит"))
				.andExpect(jsonPath("$.priority").value(20));

		send(get(BASE_URL, budgetId), user)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].merchantPattern").value("Магнит"));

		send(delete(BASE_URL + "/{ruleId}", budgetId, ruleId), user).andExpect(status().isNoContent());

		send(get(BASE_URL, budgetId), user)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));

		assertThat(countRules(budgetId)).isZero();
	}

	/** Проверяет отключение и повторное включение правила. */
	@Test
	void disablesAndEnablesClassificationRule() throws Exception {
		int ruleId = createRule();

		assertThat(ruleRepository.findActiveRules(user.getId(), budgetId)).hasSize(1);

		sendJson(put(BASE_URL + "/{ruleId}", budgetId, ruleId), user, """
				{
					"categoryId": %d,
					"mcc": "5411",
					"priority": 10,
					"active": false
				}
				""".formatted(categoryId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));

		// Отключенное правило остается доступным пользователю
		send(get(BASE_URL, budgetId), user)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].active").value(false));

		// Но при автоматической классификации не используется
		assertThat(ruleRepository.findActiveRules(user.getId(), budgetId)).isEmpty();

		sendJson(put(BASE_URL + "/{ruleId}", budgetId, ruleId), user, request(categoryId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(true));

		assertThat(ruleRepository.findActiveRules(user.getId(), budgetId)).hasSize(1);
	}

	/** Проверяет валидацию данных правила. */
	@Test
	void rejectsInvalidRules() throws Exception {
		List<String> invalidRequests = List.of(
				// Отсутствуют условия классификации
				"""
				{
					"categoryId": %d,
					"priority": 10,
					"active": true
				}
				""".formatted(categoryId),

				// Некорректный MCC-код
				"""
				{
					"categoryId": %d,
					"mcc": "123",
					"priority": 10,
					"active": true
				}
				""".formatted(categoryId),

				// Отрицательный приоритет
				"""
				{
					"categoryId": %d,
					"mcc": "5411",
					"priority": -1,
					"active": true
				}
				""".formatted(categoryId),

				// Пустые условия
				"""
				{
					"categoryId": %d,
					"merchantPattern": "   ",
					"keywordPattern": "   ",
					"priority": 10,
					"active": true
				}
				""".formatted(categoryId),

				// Отсутствует активность правила
				"""
				{
					"categoryId": %d,
					"mcc": "5411",
					"priority": 10
				}
				""".formatted(categoryId),

				// Некорректный идентификатор категории
				request(0));

		for (String body : invalidRequests) {
			sendJson(post(BASE_URL, budgetId), user, body).andExpect(status().isBadRequest());
		}

		assertThat(countRules(budgetId)).isZero();
	}

	/** Отклоняет нулевой символ даже при наличии другого корректного условия. */
	@ParameterizedTest
	@ValueSource(strings = {"merchantPattern", "keywordPattern"})
	void rejectsNullCharacterWhenCreatingRule(String field) throws Exception {
		sendJson(post(BASE_URL, budgetId), user, invalidTextRequest(field)).andExpect(status().isBadRequest());
		assertThat(countRules(budgetId)).isZero();
	}

	/** Отклоняет изменение и сохраняет все прежние поля правила. */
	@ParameterizedTest
	@ValueSource(strings = {"merchantPattern", "keywordPattern"})
	void rejectsNullCharacterWhenUpdatingRule(String field) throws Exception {
		int ruleId = createRule();
		var before = ruleRepository.findAllRules(user.getId(), budgetId);

		sendJson(put(BASE_URL + "/{ruleId}", budgetId, ruleId), user, invalidTextRequest(field))
				.andExpect(status().isBadRequest());

		assertThat(ruleRepository.findAllRules(user.getId(), budgetId)).isEqualTo(before);
	}

	/** Формирует JSON, в котором нулевой символ передан в экранированном виде. */
	private String invalidTextRequest(String field) {
		return """
				{
					"categoryId": %d,
					"mcc": "5411",
					"%s": "bad\\u0000value",
					"priority": 20,
					"active": false
				}
				""".formatted(categoryId, field);
	}

	/** Проверяет максимальную длину обоих полей при создании и изменении. */
	@ParameterizedTest
	@ValueSource(strings = {"merchantPattern", "keywordPattern"})
	void validatesTextLength(String field) throws Exception {
		String template = """
				{"categoryId":%d,"%s":"%s","priority":10,"active":true}
				""";
		String valid = template.formatted(categoryId, field, "а".repeat(255));
		String invalid = template.formatted(categoryId, field, "а".repeat(256));

		sendJson(post(BASE_URL, budgetId), user, invalid).andExpect(status().isBadRequest());
		assertThat(countRules(budgetId)).isZero();

		sendJson(post(BASE_URL, budgetId), user, valid).andExpect(status().isCreated());
		int ruleId = findRuleId(budgetId);
		var before = ruleRepository.findAllRules(user.getId(), budgetId);

		sendJson(put(BASE_URL + "/{ruleId}", budgetId, ruleId), user, invalid).andExpect(status().isBadRequest());
		assertThat(ruleRepository.findAllRules(user.getId(), budgetId)).isEqualTo(before);
	}

	/** Проверяет защиту правил чужого бюджета. */
	@Test
	void rejectsAccessToForeignBudget() throws Exception {
		int ruleId = createRule();

		send(get(BASE_URL, budgetId).param("userId", user.getId().toString()), otherUser)
				.andExpect(status().isNotFound());

		sendJson(post(BASE_URL, budgetId), otherUser, request(categoryId)).andExpect(status().isNotFound());

		sendJson(put(BASE_URL + "/{ruleId}", budgetId, ruleId), otherUser, request(categoryId))
				.andExpect(status().isNotFound());

		send(delete(BASE_URL + "/{ruleId}", budgetId, ruleId), otherUser).andExpect(status().isNotFound());

		assertThat(countRules(budgetId)).isEqualTo(1);
	}

	/** Проверяет запрет использования категории другого бюджета. */
	@Test
	void rejectsCategoryFromAnotherBudget() throws Exception {
		// Категория чужого пользователя
		sendJson(post(BASE_URL, budgetId), user, request(foreignCategoryId)).andExpect(status().isNotFound());

		// Категория собственного бюджета за другой месяц
		int anotherBudgetId = createBudget(user.getId(), "2027-01-01");

		int anotherCategoryId = createCategory(anotherBudgetId, "Развлечения");

		sendJson(post(BASE_URL, budgetId), user, request(anotherCategoryId)).andExpect(status().isNotFound());

		int ruleId = createRule();

		sendJson(put(BASE_URL + "/{ruleId}", budgetId, ruleId), user, request(anotherCategoryId))
				.andExpect(status().isNotFound());

		// После отклонения запроса первоначальная категория сохранена
		send(get(BASE_URL, budgetId), user)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].categoryId").value(categoryId));

		assertThat(countRules(budgetId)).isEqualTo(1);
	}

	/** Проверяет обработку отсутствующего бюджета и правила. */
	@Test
	void returnsNotFoundForMissingResources() throws Exception {
		send(get(BASE_URL, Integer.MAX_VALUE), user).andExpect(status().isNotFound());

		sendJson(put(BASE_URL + "/{ruleId}", budgetId, Integer.MAX_VALUE), user, request(categoryId))
				.andExpect(status().isNotFound());

		send(delete(BASE_URL + "/{ruleId}", budgetId, Integer.MAX_VALUE), user).andExpect(status().isNotFound());
	}

	/** Проверяет обязательность действительного JWT. */
	@Test
	void requiresAuthentication() throws Exception {
		mockMvc.perform(get(BASE_URL, budgetId)).andExpect(status().isUnauthorized());

		mockMvc.perform(get(BASE_URL, budgetId).header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(post(BASE_URL, budgetId)
						.contentType(MediaType.APPLICATION_JSON)
						.content(request(categoryId)))
				.andExpect(status().isUnauthorized());
	}

	/** Проверяет положительность идентификаторов. */
	@Test
	void rejectsInvalidIdentifiers() throws Exception {
		send(get(BASE_URL, 0), user).andExpect(status().isBadRequest());

		send(delete(BASE_URL + "/{ruleId}", budgetId, 0), user).andExpect(status().isBadRequest());
	}

	/** Проверяет регистрацию новых маршрутов в Swagger. */
	@Test
	void documentsClassificationRuleApi() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.paths['" + BASE_URL + "'].get").exists())
				.andExpect(jsonPath("$.paths['" + BASE_URL + "'].post.responses['201']")
						.exists())
				.andExpect(jsonPath("$.paths['" + BASE_URL + "/{ruleId}'].put").exists())
				.andExpect(jsonPath("$.paths['" + BASE_URL + "/{ruleId}'].delete.responses['204']")
						.exists());
	}

	/** Создаёт тестового пользователя. */
	private User createUser() {
		return userRepository.saveAndFlush(new User(UUID.randomUUID() + "@example.com", "test-hash", null, null));
	}

	/** Создаёт тестовый бюджет. */
	private int createBudget(int userId, String month) {
		return jdbcClient
				.sql("""
				INSERT INTO budget (user_id, month, total_amount)
				VALUES (:userId, CAST(:month AS date), 1000.00)
				RETURNING budget_id
				""")
				.param("userId", userId)
				.param("month", month)
				.query(Integer.class)
				.single();
	}

	/** Создаёт категорию тестового бюджета. */
	private int createCategory(int budgetId, String name) {
		return jdbcClient
				.sql("""
				INSERT INTO category (
					budget_id, name, limit_type_id, limit_value
				)
				VALUES (:budgetId, :name, 2, 100.00)
				RETURNING category_id
				""")
				.param("budgetId", budgetId)
				.param("name", name)
				.query(Integer.class)
				.single();
	}

	/** Создаёт правило через HTTP API. */
	private int createRule() throws Exception {
		sendJson(post(BASE_URL, budgetId), user, request(categoryId)).andExpect(status().isCreated());

		return findRuleId(budgetId);
	}

	/** Получает идентификатор созданного правила. */
	private int findRuleId(int budgetId) {
		return jdbcClient
				.sql("""
				SELECT rule_id
				FROM classification_rule
				WHERE budget_id = :budgetId
				""")
				.param("budgetId", budgetId)
				.query(Integer.class)
				.single();
	}

	/** Возвращает количество правил бюджета. */
	private long countRules(int budgetId) {
		return jdbcClient.sql("""
				SELECT count(*)
				FROM classification_rule
				WHERE budget_id = :budgetId
				""").param("budgetId", budgetId).query(Long.class).single();
	}

	/** Формирует корректный JSON-запрос создания правила. */
	private String request(int categoryId) {
		return """
				{
					"categoryId": %d,
					"mcc": "5411",
					"priority": 10,
					"active": true
				}
				""".formatted(categoryId);
	}

	/** Выполняет HTTP-запрос с действительным JWT пользователя. */
	private ResultActions send(MockHttpServletRequestBuilder request, User user) throws Exception {

		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtTokenService.issue(user)));
	}

	/** Выполняет авторизованный HTTP-запрос с JSON. */
	private ResultActions sendJson(MockHttpServletRequestBuilder request, User user, String body) throws Exception {

		return send(request.contentType(MediaType.APPLICATION_JSON).content(body), user);
	}
}
