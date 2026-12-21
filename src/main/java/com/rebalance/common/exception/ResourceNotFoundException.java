package com.rebalance.common.exception;

/** Ошибка отсутствия запрашиваемого объекта */
public class ResourceNotFoundException extends RuntimeException {
	public ResourceNotFoundException(String message) {
		super(message);
	}

	public static ResourceNotFoundException goal() {
		return new ResourceNotFoundException("Цель накоплений не найдена");
	}
}
