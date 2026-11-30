package com.rebalance.controller.budget;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.dto.request.budget.CreateCategoryRequest;
import com.rebalance.dto.request.budget.UpdateCategoryRequest;
import com.rebalance.dto.response.budget.CategoryResponse;
import com.rebalance.service.budget.CategoryService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Тесты контроллера категорий расходов */
@WebMvcTest(CategoryController.class)
class CategoryControllerTest {
	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CategoryService categoryService;

	@Test
	void createCategory_returnsCreated() throws Exception {
		CategoryResponse response = new CategoryResponse(
				1L,
				"Продукты",
				1,
				new BigDecimal("30.00"),
				new BigDecimal("15000.00"),
				new BigDecimal("5000.00"),
				new BigDecimal("10000.00"));
		when(categoryService.createCategory(eq(1L), any(CreateCategoryRequest.class)))
				.thenReturn(response);
		mockMvc.perform(post("/api/budgets/1/categories")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
						{
							"name": "Продукты",
							"limitTypeId": 1,
							"limitValue": 30.00
						}
						"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.categoryId").value(1))
				.andExpect(jsonPath("$.name").value("Продукты"))
				.andExpect(jsonPath("$.limitTypeId").value(1))
				.andExpect(jsonPath("$.limitValue").value(30.00))
				.andExpect(jsonPath("$.limitAmount").value(15000.00));
		verify(categoryService).createCategory(eq(1L), any(CreateCategoryRequest.class));
	}

	@Test
	void updateCategory_returnsOk() throws Exception {
		CategoryResponse response = new CategoryResponse(
				1L,
				"Продукты",
				1,
				new BigDecimal("40.00"),
				new BigDecimal("20000.00"),
				new BigDecimal("5000.00"),
				new BigDecimal("15000.00"));
		when(categoryService.updateCategory(eq(1L), eq(1L), any(UpdateCategoryRequest.class)))
				.thenReturn(response);
		mockMvc.perform(put("/api/budgets/1/categories/1")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
						{
							"name": "Продукты",
							"limitTypeId": 1,
							"limitValue": 40.00
						}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.categoryId").value(1))
				.andExpect(jsonPath("$.limitValue").value(40.00))
				.andExpect(jsonPath("$.limitAmount").value(20000.00));

		verify(categoryService).updateCategory(eq(1L), eq(1L), any(UpdateCategoryRequest.class));
	}

	@Test
	void deleteCategory_returnsNoContent() throws Exception {
		mockMvc.perform(delete("/api/budgets/1/categories/1")).andExpect(status().isNoContent());
		verify(categoryService).deleteCategory(1L, 1L);
	}

	@Test
	void createCategory_withPercentAbove100_returnsBadRequest() throws Exception {
		mockMvc.perform(post("/api/budgets/1/categories")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
						{
							"name": "Продукты",
							"limitTypeId": 1,
							"limitValue": 100.01
						}
						"""))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(categoryService);
	}
}
