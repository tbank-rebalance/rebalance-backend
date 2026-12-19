package com.rebalance.service.user;

import com.rebalance.dto.request.user.UpdateUserProfileRequest;
import com.rebalance.dto.response.user.UserProfileResponse;
import com.rebalance.repository.user.UserProfileRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Читает и сохраняет профиль авторизованного пользователя. */
@Service
public class UserProfileService {

	private final UserProfileRepository profileRepository;

	/** Создаёт сервис профилей. */
	public UserProfileService(UserProfileRepository profileRepository) {
		this.profileRepository = profileRepository;
	}

	/** Возвращает профиль пользователя, если его учётная запись существует. */
	public Optional<UserProfileResponse> getProfile(int userId) {
		return profileRepository.findByUserId(userId);
	}

	/** Сохраняет профиль пользователя, если его учётная запись существует. */
	public Optional<UserProfileResponse> updateProfile(int userId, UpdateUserProfileRequest request) {
		LocalDateTime updatedAt = LocalDateTime.now(ZoneOffset.UTC);
		return profileRepository.update(userId, request, updatedAt);
	}
}
