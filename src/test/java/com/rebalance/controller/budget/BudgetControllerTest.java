package com.rebalance.controller.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.dto.request.budget.CreateCategoryRequest;
import com.rebalance.entity.user.User;
import com.rebalance.repository.budget.BudgetRepository;
import com.rebalance.repository.user.UserRepository;
import com.rebalance.service.auth.JwtTokenService;
import com.rebalance.service.budget.CategoryService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Проверяет HTTP API с действующей цепочкой Spring Security, подписанными JWT и PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class BudgetControllerTest {
	private static final String URL = "/api/budgets";
	private static final String CREATE = """
			{"month":"2026-12","totalAmount":1000}
			""";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtTokenService tokens;

	@Autowired
	private UserRepository users;

	@Autowired
	private BudgetRepository budgets;

	@Autowired
	private CategoryService categories;

	@Autowired
	private JdbcTemplate jdbc;

	private User owner;
	private User other;
	private String token;

	@BeforeEach
	void setUp() {
		owner = newUser();
		other = newUser();
		token = "Bearer " + tokens.issue(owner);
	}

	@AfterEach
	void cleanUp() {
		users.deleteById(owner.getId());
		users.deleteById(other.getId());
	}

	@Test
	void createsForAuthenticatedOwnerAndFindsByIdAndMonth() throws Exception {
		int id = create();
		mvc.perform(get(URL + "/{id}", id).header(AUTHORIZATION, token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.budgetId").value(id))
				.andExpect(jsonPath("$.month").value("2026-12"))
				.andExpect(jsonPath("$.spentAmount").value(0))
				.andExpect(jsonPath("$.remainingAmount").value(1000))
				.andExpect(jsonPath("$.categories").isEmpty());
		mvc.perform(get(URL).param("month", "2026-12").header(AUTHORIZATION, token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.budgetId").value(id));
		mvc.perform(get(URL).param("month", "2026-11").header(AUTHORIZATION, token))
				.andExpect(status().isNotFound());
		mvc.perform(postBudget(CREATE)).andExpect(status().isConflict());
	}

	@Test
	void ignoresSpoofedOwnerAndHidesForeignBudgets() throws Exception {
		int id = create();
		String foreign = "Bearer " + tokens.issue(other);
		mvc.perform(get(URL + "/{id}", id)
						.header(AUTHORIZATION, foreign)
						.param("userId", owner.getId().toString()))
				.andExpect(status().isNotFound());
		mvc.perform(update(id, foreign, 600, 0).param("userId", owner.getId().toString()))
				.andExpect(status().isNotFound());
		mvc.perform(get(URL).header(AUTHORIZATION, foreign).param("month", "2026-12"))
				.andExpect(status().isNotFound());
		assertUnchanged(id);
	}

	@Test
	void requiresValidJwtAndPositiveId() throws Exception {
		mvc.perform(get(URL + "/1")).andExpect(status().isUnauthorized());
		mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(CREATE))
				.andExpect(status().isUnauthorized());
		mvc.perform(update(1, "Bearer invalid", 500, 0)).andExpect(status().isUnauthorized());
		mvc.perform(get(URL + "/0").header(AUTHORIZATION, token)).andExpect(status().isBadRequest());
		mvc.perform(get(URL + "/2147483647").header(AUTHORIZATION, token)).andExpect(status().isNotFound());
		mvc.perform(update(Integer.MAX_VALUE, token, 500, 0)).andExpect(status().isNotFound());
	}

	@Test
	void acceptsMinimumYearAndZeroAmount() throws Exception {
		mvc.perform(postBudget("""
				{"month":"0001-01","totalAmount":0}
				"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.month").value("0001-01"))
				.andExpect(jsonPath("$.totalAmount").value(0));
	}

	@ParameterizedTest
	@ValueSource(
			strings = {
				"{\"month\":\"0000-01\",\"totalAmount\":1}",
				"{\"month\":\"2026-15\",\"totalAmount\":1}",
				"{\"month\":\"2026-12\"}",
				"{\"totalAmount\":1}",
				"{\"month\":\"2026-12\",\"totalAmount\":-1}",
				"{\"month\":\"2026-12\",\"totalAmount\":0.001}"
			})
	void rejectsInvalidCreate(String body) throws Exception {
		mvc.perform(postBudget(body)).andExpect(status().isBadRequest());
	}

	@Test
	void documentsBudgetContract() throws Exception {
		mvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.paths['/api/budgets'].post.security[0].bearerAuth")
						.exists())
				.andExpect(jsonPath("$.paths['/api/budgets/{budgetId}'].put.responses['409']")
						.exists())
				.andExpect(jsonPath("$.components.schemas.CreateBudgetRequest.properties.month.type")
						.value("string"))
				.andExpect(jsonPath("$.components.schemas.CreateBudgetRequest.properties.monthValid")
						.doesNotExist())
				.andExpect(jsonPath("$.components.schemas.BudgetResponse.properties.version")
						.exists())
				.andExpect(jsonPath("$.components.schemas.UpdateBudgetRequest.required")
						.value(org.hamcrest.Matchers.hasItems("totalAmount", "expectedVersion")));
	}

	@Test
	void rejectsInvalidChangesAndMissingMonth() throws Exception {
		int id = create();
		mvc.perform(get(URL).header(AUTHORIZATION, token)).andExpect(status().isBadRequest());
		mvc.perform(get(URL).header(AUTHORIZATION, token).param("month", "0000-01"))
				.andExpect(status().isBadRequest());
		mvc.perform(update(id, token, -1, 0)).andExpect(status().isBadRequest());
		mvc.perform(update(id, token, 100, -1)).andExpect(status().isBadRequest());
		mvc.perform(put(URL + "/{id}", id)
						.header(AUTHORIZATION, token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"expectedVersion\":0}"))
				.andExpect(status().isBadRequest());
		assertUnchanged(id);
	}

	@Test
	void requiresVersionAndRejectsStaleUpdatesEvenWithSameAmount() throws Exception {
		int id = create();
		mvc.perform(put(URL + "/{id}", id)
						.header(AUTHORIZATION, token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"totalAmount\":700}"))
				.andExpect(status().isBadRequest());
		mvc.perform(update(id, token, 700, 0))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(700))
				.andExpect(jsonPath("$.version").value(1));
		mvc.perform(update(id, token, 700, 0)).andExpect(status().isConflict());
		mvc.perform(update(id, token, 900, 0)).andExpect(status().isConflict());
		mvc.perform(update(id, token, 700, 1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.version").value(1));
	}

	@Test
	void rejectsReductionBelowLimitsButAcceptsExactSum() throws Exception {
		int id = create();
		addCategory(id, "Продукты", 2, 500);
		addCategory(id, "Транспорт", 2, 300);
		mvc.perform(update(id, token, 600, 0)).andExpect(status().isBadRequest());
		assertUnchanged(id);
		mvc.perform(update(id, token, 800, 0))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(800))
				.andExpect(jsonPath("$.version").value(1));
	}

	@Test
	void recalculatesPercentageAndCountsUncategorizedExpenses() throws Exception {
		int id = create();
		int category = addCategory(id, "Продукты", 1, 100);
		addOperation(id, category, 1, 100);
		addOperation(id, category, 2, 20);
		addOperation(id, null, 1, 50);
		addOperation(id, null, 4, 300);
		mvc.perform(update(id, token, 800, 0))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.spentAmount").value(130))
				.andExpect(jsonPath("$.remainingAmount").value(670))
				.andExpect(jsonPath("$.categories[0].limitAmount").value(800))
				.andExpect(jsonPath("$.categories[0].spentAmount").value(80))
				.andExpect(jsonPath("$.categories[0].remainingAmount").value(720));
	}

	private User newUser() {
		return users.saveAndFlush(new User(UUID.randomUUID() + "@example.com", "test-hash", null, null));
	}

	private int create() throws Exception {
		mvc.perform(postBudget(CREATE).param("userId", other.getId().toString()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.budgetId").isNumber())
				.andExpect(jsonPath("$.totalAmount").value(1000))
				.andExpect(jsonPath("$.version").value(0));
		return jdbc.queryForObject("SELECT budget_id FROM budget WHERE user_id = ?", Integer.class, owner.getId());
	}

	private MockHttpServletRequestBuilder postBudget(String body) {
		return post(URL)
				.header(AUTHORIZATION, token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body);
	}

	private MockHttpServletRequestBuilder update(int id, String authorization, int amount, long version) {
		return put(URL + "/{id}", id)
				.header(AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"totalAmount":%d,"expectedVersion":%d}
						""".formatted(amount, version));
	}

	private void assertUnchanged(int id) {
		var saved = budgets.findById(id).orElseThrow();
		assertThat(saved.getTotalAmount()).isEqualByComparingTo("1000");
		assertThat(saved.getVersion()).isZero();
	}

	private int addCategory(int id, String name, int type, int limit) {
		return categories
				.createCategory(owner.getId(), id, new CreateCategoryRequest(name, type, BigDecimal.valueOf(limit)))
				.categoryId()
				.intValue();
	}

	private void addOperation(int id, Integer category, int type, int amount) {
		jdbc.update("""
				INSERT INTO transaction (user_id,budget_id,category_id,amount,transaction_type_id,
					source_id,classification_method_id,transaction_date)
				VALUES (?,?,?,?,?,2,2,'2026-12-01')
				""", owner.getId(), id, category, amount, type);
	}
}
