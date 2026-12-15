package com.rebalance.entity.category;

/** Тип лимита категории. */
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
}
