package com.rebalance.controller.transaction;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.dto.request.transaction.TransactionFilter;
import com.rebalance.dto.request.transaction.TransactionType;
import com.rebalance.dto.request.transaction.UpdateTransactionCategoryRequest;
import com.rebalance.dto.response.transaction.TransactionImportResponse;
import com.rebalance.dto.response.transaction.TransactionPageResponse;
import com.rebalance.dto.response.transaction.TransactionResponse;
import com.rebalance.service.transaction.BankImportUnavailableException;
import com.rebalance.service.transaction.TransactionService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

/** Проверки HTTP-контракта API транзакций. */
@WebMvcTest(TransactionController.class)
@AutoConfigureMockMvc(addFilters = false)
class TransactionControllerTests {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private TransactionService transactionService;

	/** Проверяет преобразование всех фильтров и сериализацию списка. */
	@Test
	void returnsMatchingTransactions() throws Exception {
		TransactionFilter filter = new TransactionFilter(
				LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), 7, TransactionType.PURCHASE);
		when(transactionService.findTransactions(1, filter, 0, 20))
				.thenReturn(new TransactionPageResponse(List.of(transaction(7)), 0, 20, false));

		mvc.perform(get("/transactions")
						.principal(() -> "1")
						.param("from", "2026-11-01")
						.param("to", "2026-11-30")
						.param("categoryId", "7")
						.param("type", "PURCHASE"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].transactionId").value(42))
				.andExpect(jsonPath("$.items[0].type").value("PURCHASE"));
	}

	/** Проверяет, что пустой фильтр допустим, а пустая страница содержит пустой массив. */
	@Test
	void returnsEmptyListWithoutFilters() throws Exception {
		when(transactionService.findTransactions(1, new TransactionFilter(null, null, null, null), 0, 20))
				.thenReturn(new TransactionPageResponse(List.of(), 0, 20, false));

		mvc.perform(get("/transactions").principal(() -> "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items").isEmpty());
	}

	/** Проверяет ошибки привязки и валидации фильтров. */
	@Test
	void rejectsInvalidFilters() throws Exception {
		mvc.perform(get("/transactions").param("from", "2026-12-01").param("to", "2026-11-30"))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/transactions").param("from", "yesterday")).andExpect(status().isBadRequest());
		mvc.perform(get("/transactions").param("type", "OTHER")).andExpect(status().isBadRequest());
		mvc.perform(get("/transactions").param("categoryId", "0")).andExpect(status().isBadRequest());
		mvc.perform(get("/transactions").param("page", "-1")).andExpect(status().isBadRequest());
		mvc.perform(get("/transactions").param("size", "101")).andExpect(status().isBadRequest());
		verifyNoInteractions(transactionService);
	}

	/** Проверяет смену категории и сохранение ответа 404 от сервиса. */
	@Test
	void returnsUpdatedTransactionOrNotFound() throws Exception {
		UpdateTransactionCategoryRequest request = new UpdateTransactionCategoryRequest(7);
		when(transactionService.updateCategory(1, 42, request)).thenReturn(transaction(7));
		when(transactionService.updateCategory(1, 43, request))
				.thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));

		mvc.perform(put("/transactions/42/category")
						.principal(() -> "1")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":7}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.categoryId").value(7));
		mvc.perform(put("/transactions/43/category")
						.principal(() -> "1")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":7}"))
				.andExpect(status().isNotFound());
	}

	/** Проверяет обязательность и положительность идентификаторов. */
	@Test
	void rejectsInvalidCategoryChange() throws Exception {
		for (String body : List.of("{}", "{\"categoryId\":0}")) {
			mvc.perform(put("/transactions/42/category")
							.contentType(MediaType.APPLICATION_JSON)
							.content(body))
					.andExpect(status().isBadRequest());
		}
		mvc.perform(put("/transactions/0/category")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"categoryId\":7}"))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(transactionService);
	}

	/** Проверяет результат импорта и предусмотренные статусы при сбоях. */
	@Test
	void returnsImportResultOrServiceError() throws Exception {
		when(transactionService.importTransactions(1, YearMonth.of(2026, 11)))
				.thenReturn(new TransactionImportResponse(3, 1, 0))
				.thenThrow(new BankImportUnavailableException())
				.thenThrow(new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR));
		mvc.perform(post("/transactions/import").principal(() -> "1").param("month", "2026-11"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.importedCount").value(3))
				.andExpect(jsonPath("$.skippedCount").value(1));
		mvc.perform(post("/transactions/import").principal(() -> "1").param("month", "2026-11"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "60"));
		mvc.perform(post("/transactions/import").principal(() -> "1").param("month", "2026-11"))
				.andExpect(status().isInternalServerError());
	}

	/** Создаёт пример операции для ответа контроллера. */
	private static TransactionResponse transaction(int categoryId) {
		return new TransactionResponse(
				42,
				LocalDateTime.of(2026, 11, 15, 10, 30),
				new BigDecimal("499.90"),
				TransactionType.PURCHASE,
				categoryId,
				"Продукты");
	}
}
