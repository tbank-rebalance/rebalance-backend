package com.rebalance.controller;

import java.security.Principal;
import java.util.function.Supplier;

/** Извлекает идентификатор пользователя из подтверждённой аутентификации. */
public final class CurrentUser {

	private CurrentUser() {}

	/** Возвращает положительный идентификатор или создаёт ошибку контроллера. */
	public static int requireId(Principal principal, Supplier<? extends RuntimeException> unauthorized) {
		if (principal != null) {
			try {
				int userId = Integer.parseInt(principal.getName());
				if (userId > 0) {
					return userId;
				}
			} catch (NumberFormatException exception) {
				throw unauthorized.get();
			}
		}
		throw unauthorized.get();
	}
}
