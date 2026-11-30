package com.rebalance.controller.budget;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.dto.request.budget.CreateBudgetRequest;
import com.rebalance.dto.request.budget.UpdateBudgetRequest;
import com.rebalance.dto.response.budget.BudgetResponse;
import com.rebalance.service.budget.BudgetService;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Тесты контроллера бюджетов */
@WebMvcTest(BudgetController.class)
class BudgetControllerTest {
	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private BudgetService budgetService;

	@Test
	void createBudget_returnsCreated() throws Exception {
		BudgetResponse response = new BudgetResponse(
				1L,
				"2026-12",
				new BigDecimal("50000.00"),
				new BigDecimal("12000.00"),
				new BigDecimal("38000.00"),
				List.of());
		when(budgetService.createBudget(any(CreateBudgetRequest.class))).thenReturn(response);

		mockMvc.perform(post("/api/budgets")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
						{
							"month": "2026-12",
							"totalAmount": 50000.00
						}
						"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.budgetId").value(1))
				.andExpect(jsonPath("$.month").value("2026-12"))
				.andExpect(jsonPath("$.totalAmount").value(50000.00));
		verify(budgetService).createBudget(any(CreateBudgetRequest.class));
	}

	@Test
	void getBudget_returnsOk() throws Exception {
		BudgetResponse response = new BudgetResponse(
				1L,
				"2026-12",
				new BigDecimal("50000.00"),
				new BigDecimal("12000.00"),
				new BigDecimal("38000.00"),
				List.of());
		when(budgetService.getBudget(1L)).thenReturn(response);
		mockMvc.perform(get("/api/budgets/1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.budgetId").value(1))
				.andExpect(jsonPath("$.month").value("2026-12"))
				.andExpect(jsonPath("$.remainingAmount").value(38000.00));
		verify(budgetService).getBudget(1L);
	}

	@Test
	void updateBudget_returnsOk() throws Exception {
		BudgetResponse response = new BudgetResponse(
				1L,
				"2026-12",
				new BigDecimal("60000.00"),
				new BigDecimal("12000.00"),
				new BigDecimal("48000.00"),
				List.of());
		when(budgetService.updateBudget(org.mockito.ArgumentMatchers.eq(1L), any(UpdateBudgetRequest.class)))
				.thenReturn(response);
		mockMvc.perform(put("/api/budgets/1")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
						{
							"totalAmount": 60000.00
						}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.budgetId").value(1))
				.andExpect(jsonPath("$.totalAmount").value(60000.00));
		verify(budgetService).updateBudget(org.mockito.ArgumentMatchers.eq(1L), any(UpdateBudgetRequest.class));
	}

	@Test
	void createBudget_withInvalidMonth_returnsBadRequest() throws Exception {
		mockMvc.perform(post("/api/budgets")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
						{
							"month": "2026-15",
							"totalAmount": 50000.00
						}
						"""))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(budgetService);
	}
}
