package com.rebalance.repository.user;

import com.rebalance.dto.request.user.UpdateUserProfileRequest;
import com.rebalance.dto.response.user.UserProfileResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Читает и обновляет публичные поля учётной записи. */
@Repository
public class UserProfileRepository {

	private final JdbcClient jdbcClient;

	/** Создаёт репозиторий профилей. */
	public UserProfileRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/** Возвращает профиль пользователя с указанным идентификатором. */
	public Optional<UserProfileResponse> findByUserId(int userId) {
		return jdbcClient
				.sql("""
				SELECT user_id, email, first_name, last_name, avatar_url
				FROM "user"
				WHERE user_id = :userId
				""")
				.param("userId", userId)
				.query((row, rowNumber) -> mapProfile(row))
				.optional();
	}

	/** Сохраняет имя, фамилию и ссылку на фото и возвращает обновлённый профиль. */
	public Optional<UserProfileResponse> update(
			int userId, UpdateUserProfileRequest request, LocalDateTime updatedAt) {
		return jdbcClient
				.sql("""
				UPDATE "user"
				SET first_name = :firstName, last_name = :lastName, avatar_url = :avatarUrl,
					updated_at = :updatedAt
				WHERE user_id = :userId
				RETURNING user_id, email, first_name, last_name, avatar_url
				""")
				.param("userId", userId)
				.param("firstName", request.firstName())
				.param("lastName", request.lastName())
				.param("avatarUrl", request.avatarUrl(), Types.VARCHAR)
				.param("updatedAt", updatedAt)
				.query((row, rowNumber) -> mapProfile(row))
				.optional();
	}

	/** Преобразует строку БД в данные профиля без учётных секретов. */
	private static UserProfileResponse mapProfile(ResultSet row) throws SQLException {
		return new UserProfileResponse(
				row.getInt("user_id"),
				row.getString("email"),
				row.getString("first_name"),
				row.getString("last_name"),
				row.getString("avatar_url"));
	}
}
