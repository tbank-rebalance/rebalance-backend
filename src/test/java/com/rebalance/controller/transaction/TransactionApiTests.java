package com.rebalance.controller.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Проверяет контроллер и настоящий репозиторий транзакций на PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Transactional
class TransactionApiTests {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcClient jdbcClient;

	/** Проверяет границы периода, фильтры, устойчивый порядок и пустую страницу. */
	@Test
	@Sql("/sql/transactions.sql")
	void pagesFilteredTransactionsOfCurrentUser() throws Exception {
		mvc.perform(listPage(0))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].transactionId").value(contains(103, 102)))
				.andExpect(jsonPath("$.hasNext").value(true));
		mvc.perform(listPage(1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].transactionId").value(contains(101)))
				.andExpect(jsonPath("$.hasNext").value(false));
		mvc.perform(listPage(2))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items").isEmpty());
		mvc.perform(get("/transactions").principal(() -> "101"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].transactionId").value(contains(107, 106, 105, 103, 102, 101)));
	}

	/** Проверяет одинаковый отказ для чужой операции и для категории из другого бюджета. */
	@Test
	@Sql("/sql/transactions.sql")
	void updatesOnlyOwnedTransactionInItsBudget() throws Exception {
		mvc.perform(changeCategory(104, 102)).andExpect(status().isNotFound());
		mvc.perform(changeCategory(101, 103)).andExpect(status().isNotFound());
		mvc.perform(changeCategory(101, 104)).andExpect(status().isNotFound());
		mvc.perform(changeCategory(999, 102)).andExpect(status().isNotFound());
		mvc.perform(changeCategory(101, 102))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.categoryId").value(102));
		String method = jdbcClient.sql("""
				SELECT cm.name FROM transaction t
				JOIN classification_method cm ON cm.id = t.classification_method_id
				WHERE t.transaction_id = 101 AND t.category_id = 102
				""").query(String.class).single();
		assertThat(method).isEqualTo("MANUAL");
	}

	/** Проверяет, что доступ без пользователя закрыт, а импорт объявляет время повтора. */
	@Test
	void requiresPrincipalAndReturnsRetryAfterForUnavailableBank() throws Exception {
		mvc.perform(get("/transactions")).andExpect(status().isUnauthorized());
		mvc.perform(post("/transactions/import").param("month", "2026-11")).andExpect(status().isUnauthorized());
		mvc.perform(post("/transactions/import").principal(() -> "101")).andExpect(status().isBadRequest());
		mvc.perform(post("/transactions/import").principal(() -> "101").param("month", "2026-13"))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/transactions/import").principal(() -> "101").param("month", "2026-11"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "60"));
	}

	/** Проверяет регистрацию трёх операций, параметров страницы и заголовка 503 в Swagger. */
	@Test
	void documentsTransactionContract() throws Exception {
		mvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme")
						.value("bearer"))
				.andExpect(jsonPath("$.paths['/transactions'].get.security[0].bearerAuth")
						.exists())
				.andExpect(jsonPath("$.paths['/transactions'].get.parameters[*].name")
						.value(hasItems("from", "to", "categoryId", "type", "page", "size")))
				.andExpect(jsonPath("$.paths['/transactions/{transactionId}/category'].put.responses['404']")
						.exists())
				.andExpect(jsonPath("$.paths['/transactions/import'].post.responses['503'].headers['Retry-After']")
						.exists());
	}

	/** Строит запрос страницы со всеми фильтрами. */
	private static MockHttpServletRequestBuilder listPage(int page) {
		return get("/transactions")
				.principal(() -> "101")
				.param("from", "2026-11-01")
				.param("to", "2026-11-30")
				.param("categoryId", "101")
				.param("type", "PURCHASE")
				.param("page", Integer.toString(page))
				.param("size", "2");
	}

	/** Строит запрос изменения категории от владельца тестового бюджета. */
	private static MockHttpServletRequestBuilder changeCategory(int transactionId, int categoryId) {
		return put("/transactions/{id}/category", transactionId)
				.principal(() -> "101")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryId\":%d}".formatted(categoryId));
	}
}
