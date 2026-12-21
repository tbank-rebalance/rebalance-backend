package com.rebalance.entity.category;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Категория расходов бюджета */
@Entity
@Table(name = "category")
public class Category {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "category_id")
	private Integer id;

	@Column(name = "budget_id", nullable = false, updatable = false)
	private Integer budgetId;

	@Column(nullable = false, length = 100)
	private String name;

	@Column(name = "limit_type_id", nullable = false)
	private Integer limitTypeId;

	@Column(name = "limit_value", nullable = false, precision = 12, scale = 2)
	private BigDecimal limitValue;

	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at")
	private LocalDateTime updatedAt;

	protected Category() {}

	public Category(Integer budgetId, String name, Integer limitTypeId, BigDecimal limitValue) {

		this.budgetId = budgetId;
		this.name = name;
		this.limitTypeId = limitTypeId;
		this.limitValue = limitValue;
	}

	@PrePersist
	private void onCreate() {
		createdAt = LocalDateTime.now();
	}

	@PreUpdate
	private void onUpdate() {
		updatedAt = LocalDateTime.now();
	}

	public Integer getId() {
		return id;
	}

	public Integer getBudgetId() {
		return budgetId;
	}

	public String getName() {
		return name;
	}

	public Integer getLimitTypeId() {
		return limitTypeId;
	}

	public BigDecimal getLimitValue() {
		return limitValue;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public LocalDateTime getUpdatedAt() {
		return updatedAt;
	}

	/** Изменяет название и значение лимита категории */
	public void update(String name, BigDecimal limitValue) {
		this.name = name;
		this.limitValue = limitValue;
	}

	/** Изменяет тип и значение лимита при перераспределении */
	public void updateLimit(Integer limitTypeId, BigDecimal limitValue) {
		this.limitTypeId = limitTypeId;
		this.limitValue = limitValue;
	}
}
