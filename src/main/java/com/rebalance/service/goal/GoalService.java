package com.rebalance.service.goal;

import com.rebalance.common.exception.ResourceNotFoundException;
import com.rebalance.dto.request.goal.SaveGoalRequest;
import com.rebalance.dto.response.goal.GoalResponse;
import com.rebalance.repository.goal.GoalRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Управляет параметрами целей накоплений пользователя. */
@Service
public class GoalService {

	private final GoalRepository goals;
	private final Clock clock;

	/** Создаёт сервис целей с часами приложения. */
	public GoalService(GoalRepository goals, Clock clock) {
		this.goals = goals;
		this.clock = clock;
	}

	/** Проверяет срок и создаёт цель. */
	public GoalResponse create(int userId, SaveGoalRequest request) {
		validateDeadline(request.deadline());
		return goals.create(userId, request);
	}

	/** Возвращает все цели пользователя. */
	public List<GoalResponse> list(int userId) {
		return goals.findAll(userId);
	}

	/** Возвращает цель владельца или сообщает, что она не найдена. */
	public GoalResponse get(int userId, int goalId) {
		return goals.find(userId, goalId).orElseThrow(GoalService::notFound);
	}

	/** Проверяет срок и обновляет цель владельца. */
	public GoalResponse update(int userId, int goalId, SaveGoalRequest request) {
		validateDeadline(request.deadline());
		return goals.update(userId, goalId, request, LocalDateTime.now(clock)).orElseThrow(GoalService::notFound);
	}

	/** Удаляет цель владельца. */
	public void delete(int userId, int goalId) {
		if (!goals.delete(userId, goalId)) {
			throw notFound();
		}
	}

	/** Проверяет, что срок не раньше сегодняшней даты. */
	private void validateDeadline(LocalDate deadline) {
		if (deadline.isBefore(LocalDate.now(clock))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Срок цели не может быть в прошлом");
		}
	}

	/** Возвращает одинаковую ошибку для отсутствующей и чужой цели. */
	private static ResourceNotFoundException notFound() {
		return new ResourceNotFoundException("Цель накоплений не найдена");
	}
}
