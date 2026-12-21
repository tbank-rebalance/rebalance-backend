package com.rebalance.entity.budget;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;

/** Месячный бюджет пользователя. */
@Entity
@Table(name = "budget")
public class Budget {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "budget_id")
	private Integer id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private Integer userId;

	@Column(nullable = false, updatable = false)
	private LocalDate month;

	@Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal totalAmount;

	@Version
	@Column(nullable = false)
	private long version;

	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at")
	private LocalDateTime updatedAt;

	protected Budget() {}

	/** Создаёт месячный бюджет пользователя. */
	public Budget(Integer userId, YearMonth month, BigDecimal totalAmount) {
		this.userId = userId;
		this.month = month.atDay(1);
		this.totalAmount = totalAmount;
	}

	/** Устанавливает дату создания перед сохранением бюджета. */
	@PrePersist
	private void onCreate() {
		createdAt = LocalDateTime.now(ZoneOffset.UTC);
	}

	/** Устанавливает дату последнего изменения бюджета. */
	@PreUpdate
	private void onUpdate() {
		updatedAt = LocalDateTime.now(ZoneOffset.UTC);
	}

	/** Возвращает идентификатор бюджета. */
	public Integer getId() {
		return id;
	}

	/** Возвращает идентификатор владельца бюджета. */
	public Integer getUserId() {
		return userId;
	}

	/** Возвращает месяц бюджета. */
	public YearMonth getMonth() {
		return YearMonth.from(month);
	}

	/** Возвращает общую сумму бюджета. */
	public BigDecimal getTotalAmount() {
		return totalAmount;
	}

	/** Возвращает текущую версию бюджета. */
	public long getVersion() {
		return version;
	}

	/** Возвращает дату создания бюджета. */
	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	/** Возвращает дату последнего изменения бюджета. */
	public LocalDateTime getUpdatedAt() {
		return updatedAt;
	}

	/** Изменяет общую сумму бюджета. */
	public void updateTotalAmount(BigDecimal totalAmount) {
		this.totalAmount = totalAmount;
	}
}
