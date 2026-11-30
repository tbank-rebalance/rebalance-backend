package com.rebalance.controller.transaction;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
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
}
