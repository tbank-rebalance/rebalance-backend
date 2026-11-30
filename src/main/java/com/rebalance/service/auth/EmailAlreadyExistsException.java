package com.rebalance.service.auth;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Конфликт при регистрации пользователя с уже занятым email. */
public class EmailAlreadyExistsException extends ResponseStatusException {

	/** Создаёт ошибку со статусом HTTP 409. */
	public EmailAlreadyExistsException() {
		super(HttpStatus.CONFLICT, "Пользователь с таким email уже зарегистрирован");
	}
}
