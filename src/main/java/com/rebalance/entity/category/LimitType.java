package com.rebalance.entity.category;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Тип лимита категории */
public enum LimitType {
	PERCENT(1),
	AMOUNT(2);

	private final int id;

	LimitType(int id) {
		this.id = id;
	}

	public int getId() {
		return id;
	}

	/** Возвращает тип лимита по идентификатору */
	public static LimitType fromId(Integer id) {

		if (id != null) {
			for (LimitType type : values()) {
				if (type.id == id) {
					return type;
				}
			}
		}

		throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустимый тип лимита");
	}
}
