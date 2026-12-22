package com.rebalance.controller.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rebalance.TestcontainersConfiguration;
import com.rebalance.entity.user.User;
import com.rebalance.repository.user.UserRepository;
import com.rebalance.service.auth.JwtTokenService;
import com.rebalance.service.notification.NotificationPushSender;
import com.rebalance.service.notification.NotificationService;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Проверяет сохранение и доставку уведомлений на PostgreSQL с реальной JWT-аутентификацией. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class NotificationApiTests {

	private static final String URL = "/api/notifications";

	@Autowired
	private NotificationService service;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private UserRepository users;

	@Autowired
	private JwtTokenService tokens;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@MockitoBean
	private NotificationPushSender push;

	private User owner;
	private User other;
	private int budgetId;
	private int categoryId;

	@BeforeEach
	void setUp() {
		reset(push);
		owner = users.saveAndFlush(new User(UUID.randomUUID() + "@example.com", "test-hash", null, null));
		other = users.saveAndFlush(new User(UUID.randomUUID() + "@example.com", "test-hash", null, null));
		budgetId = createBudget(owner.getId(), "2026-12-01");
		categoryId = createCategory(budgetId);
	}

	@AfterEach
	void cleanUp() {
		users.deleteById(owner.getId());
		users.deleteById(other.getId());
	}

	@Test
	void savesEachThresholdOnceAndAllowsNewBudgetMonth() {
		assertThat(check(799)).isZero();
		assertThat(check(800)).isEqualTo(1);
		assertThat(check(999)).isZero();
		assertThat(check(1000)).isEqualTo(1);
		assertThat(check(100)).isZero();
		assertThat(check(1200)).isZero();
		assertThat(service.findNotifications(owner.getId(), 0, 20).items())
				.extracting(item -> item.thresholdPercent())
				.containsExactlyInAnyOrder(80, 100);
		assertThat(service.findNotifications(owner.getId(), 0, 20).items()).allMatch(item -> item.pushSentAt() != null);
		verify(push, times(2)).send(eq(owner.getId()), any());

		int nextBudget = createBudget(owner.getId(), "2027-01-01");
		int nextCategory = createCategory(nextBudget);
		assertThat(service.checkCategoryLimit(
						owner.getId(), nextBudget, nextCategory, BigDecimal.valueOf(800), BigDecimal.valueOf(1000)))
				.isEqualTo(1);
		assertThat(service.findNotifications(owner.getId(), 0, 20).items()).hasSize(3);
	}

	@Test
	void protectsNotificationCenterAndMarksReadIdempotently() throws Exception {
		check(1000);
		assertThat(service.checkCategoryLimit(
						other.getId(), budgetId, categoryId, BigDecimal.valueOf(1000), BigDecimal.valueOf(1000)))
				.isZero();
		int id = service.findNotifications(owner.getId(), 0, 20)
				.items()
				.getFirst()
				.notificationId();

		mvc.perform(get(URL)).andExpect(status().isUnauthorized());
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner))
						.param("size", "1")
						.param("userId", other.getId().toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].notificationId").value(id))
				.andExpect(jsonPath("$.items[0].read").value(false))
				.andExpect(jsonPath("$.hasNext").value(true));
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner))
						.param("page", "1")
						.param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.hasNext").value(false));
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)).param("size", "101"))
				.andExpect(status().isBadRequest());
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(other)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items").isEmpty());
		mvc.perform(put(URL + "/{id}/read", id).header(AUTHORIZATION, bearer(other)))
				.andExpect(status().isNotFound());
		mvc.perform(put(URL + "/{id}/read", 0).header(AUTHORIZATION, bearer(owner)))
				.andExpect(status().isBadRequest());
		assertThat(service.findNotifications(owner.getId(), 0, 20)
						.items()
						.getFirst()
						.read())
				.isFalse();
		for (int i = 0; i < 2; i++) {
			mvc.perform(put(URL + "/{id}/read", id).header(AUTHORIZATION, bearer(owner)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.read").value(true));
		}
	}

	@Test
	void keepsNotificationWhenPushFailsAndDoesNotSendAgainOnRepeatedCheck() throws Exception {
		doThrow(new IllegalStateException("push unavailable")).when(push).send(eq(owner.getId()), any());
		assertThat(check(800)).isEqualTo(1);
		assertThat(check(800)).isZero();
		mvc.perform(get(URL).header(AUTHORIZATION, bearer(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].thresholdPercent").value(80));
		assertThat(service.findNotifications(owner.getId(), 0, 20)
						.items()
						.getFirst()
						.pushSentAt())
				.isNull();
		verify(push).send(eq(owner.getId()), any());
	}

	@Test
	void doesNotSendPushWhenTransactionRollsBack() {
		var transaction = new TransactionTemplate(transactionManager);
		transaction.executeWithoutResult(status -> {
			assertThat(check(1000)).isEqualTo(2);
			verifyNoInteractions(push);
			status.setRollbackOnly();
		});
		assertThat(service.findNotifications(owner.getId(), 0, 20).items()).isEmpty();
		verifyNoInteractions(push);
	}

	@Test
	void preventsDuplicateNotificationsWhenChecksRunConcurrently() throws Exception {
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> awaitAndCheck(ready, start));
			var second = executor.submit(() -> awaitAndCheck(ready, start));
			try {
				assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			} finally {
				start.countDown();
			}
			assertThat(first.get(15, TimeUnit.SECONDS) + second.get(15, TimeUnit.SECONDS))
					.isEqualTo(2);
		}
		assertThat(service.findNotifications(owner.getId(), 0, 20).items()).hasSize(2);
		verify(push, times(2)).send(eq(owner.getId()), any());
	}

	private int awaitAndCheck(CountDownLatch ready, CountDownLatch start) throws InterruptedException {
		ready.countDown();
		if (!start.await(5, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Не получен сигнал запуска");
		}
		return check(1000);
	}

	private int check(int spent) {
		return service.checkCategoryLimit(
				owner.getId(), budgetId, categoryId, BigDecimal.valueOf(spent), BigDecimal.valueOf(1000));
	}

	private int createBudget(int userId, String month) {
		return jdbc.queryForObject("""
				INSERT INTO budget (user_id, month, total_amount)
				VALUES (?, CAST(? AS date), 1000) RETURNING budget_id
				""", Integer.class, userId, month);
	}

	private int createCategory(int id) {
		return jdbc.queryForObject("""
				INSERT INTO category (budget_id, name, limit_type_id, limit_value)
				VALUES (?, 'Продукты', 2, 1000) RETURNING category_id
				""", Integer.class, id);
	}

	private String bearer(User user) {
		return "Bearer " + tokens.issue(user);
	}
}
