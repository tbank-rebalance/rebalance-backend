package com.rebalance.domain.transaction;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Единое правило календарных периодов для операций, хранимых в UTC. */
public final class TransactionDates {
	private TransactionDates() {}

	public static LocalDateTime startOfDayUtc(LocalDate date, ZoneId zone) {
		return LocalDateTime.ofInstant(date.atStartOfDay(zone).toInstant(), ZoneOffset.UTC);
	}

	public static YearMonth monthOf(LocalDateTime utc, ZoneId zone) {
		return YearMonth.from(utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(zone));
	}
}
