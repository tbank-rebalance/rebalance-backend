package com.rebalance.service.user;

import com.rebalance.dto.request.user.UpdateUserProfileRequest;
import com.rebalance.dto.response.user.UserProfileResponse;
import com.rebalance.repository.user.UserProfileRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Читает и сохраняет профиль авторизованного пользователя. */
@Service
public class UserProfileService {

	private final UserProfileRepository profileRepository;

	/** Создаёт сервис профилей. */
	public UserProfileService(UserProfileRepository profileRepository) {
		this.profileRepository = profileRepository;
	}

	/** Возвращает профиль пользователя, если его учётная запись существует. */
	public UserProfileResponse getProfile(int userId) {
		return profileRepository.findByUserId(userId).orElseThrow(UserProfileService::unauthorized);
	}

	/** Сохраняет профиль пользователя, если его учётная запись существует. */
	public UserProfileResponse updateProfile(int userId, UpdateUserProfileRequest request) {
		LocalDateTime updatedAt = LocalDateTime.now(ZoneOffset.UTC);
		return profileRepository.update(userId, request, updatedAt).orElseThrow(UserProfileService::unauthorized);
	}

	/** Создаёт ответ для токена, чей пользователь больше не существует. */
	private static ResponseStatusException unauthorized() {
		return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Требуется авторизация");
	}
}
