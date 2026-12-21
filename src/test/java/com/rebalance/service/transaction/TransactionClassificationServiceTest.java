package com.rebalance.service.transaction;

import static org.assertj.core.api.Assertions.assertThat;

import com.rebalance.domain.transaction.BankOperation;
import com.rebalance.domain.transaction.BankOperation.Type;
import com.rebalance.domain.transaction.ClassificationRule;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Тесты автоматической классификации банковских операций. */
class TransactionClassificationServiceTest {

	private final TransactionClassificationService classificationService = new TransactionClassificationService();

	/** Проверяет определение категории по MCC-коду. */
	@Test
	void classifiesByMcc() {
		BankOperation operation = operation(Type.PURCHASE, "Магазин", "5411", null);

		List<ClassificationRule> rules = List.of(new ClassificationRule(1, null, "5411", null, 10));

		assertThat(classificationService.classify(operation, rules)).contains(1);
	}

	/** Проверяет определение категории по названию торговой точки. */
	@Test
	void classifiesByMerchant() {
		BankOperation operation = operation(Type.PURCHASE, "ЯНДЕКС ТАКСИ", null, null);

		List<ClassificationRule> rules = List.of(new ClassificationRule(2, "Яндекс Такси", null, null, 10));

		assertThat(classificationService.classify(operation, rules)).contains(2);
	}

	/** Проверяет определение категории по ключевому слову. */
	@Test
	void classifiesByKeyword() {
		BankOperation operation = operation(Type.PURCHASE, null, null, "Оплата билета в кинотеатр");

		List<ClassificationRule> rules = List.of(new ClassificationRule(3, null, null, "Кинотеатр", 10));

		assertThat(classificationService.classify(operation, rules)).contains(3);
	}

	/** Проверяет выбор правила с наивысшим приоритетом. */
	@Test
	void selectsRuleWithHighestPriority() {
		BankOperation operation = operation(Type.PURCHASE, "Магазин Магнит", "5411", null);

		List<ClassificationRule> rules = List.of(
				new ClassificationRule(2, "Магнит", null, null, 20), new ClassificationRule(1, null, "5411", null, 10));

		assertThat(classificationService.classify(operation, rules)).contains(1);
	}

	/** Проверяет обязательность всех условий одного правила. */
	@Test
	void requiresAllRuleConditions() {
		BankOperation operation = operation(Type.PURCHASE, "Магазин Магнит", "5411", null);

		List<ClassificationRule> rules = List.of(new ClassificationRule(1, "Магнит", "5812", null, 10));

		assertThat(classificationService.classify(operation, rules)).isEmpty();
	}

	/** Проверяет обработку неоднозначной классификации. */
	@Test
	void leavesAmbiguousOperationUnclassified() {
		BankOperation operation = operation(Type.PURCHASE, "Магазин", "5411", null);

		List<ClassificationRule> rules = List.of(
				new ClassificationRule(1, null, "5411", null, 10), new ClassificationRule(2, null, "5411", null, 10));

		assertThat(classificationService.classify(operation, rules)).isEmpty();
	}

	/** Проверяет обработку операции без подходящего правила. */
	@Test
	void leavesUnknownOperationUnclassified() {
		BankOperation operation = operation(Type.PURCHASE, "Неизвестный магазин", "9999", null);

		List<ClassificationRule> rules = List.of(new ClassificationRule(1, null, "5411", null, 10));

		assertThat(classificationService.classify(operation, rules)).isEmpty();

		assertThat(classificationService.classify(operation, List.of())).isEmpty();
	}

	/** Проверяет возможность классификации возврата. */
	@Test
	void classifiesRefund() {
		BankOperation operation = operation(Type.REFUND, "Магнит", "5411", null);

		List<ClassificationRule> rules = List.of(new ClassificationRule(1, null, "5411", null, 10));

		assertThat(classificationService.classify(operation, rules)).contains(1);
	}

	/** Проверяет отсутствие автоматической классификации переводов и пополнений. */
	@Test
	void doesNotClassifyTransfersAndTopUps() {
		List<ClassificationRule> rules = List.of(new ClassificationRule(1, null, "5411", null, 10));

		BankOperation transfer = operation(Type.TRANSFER, "Магазин", "5411", null);

		BankOperation topUp = operation(Type.TOP_UP, "Магазин", "5411", null);

		assertThat(classificationService.classify(transfer, rules)).isEmpty();

		assertThat(classificationService.classify(topUp, rules)).isEmpty();
	}

	/** Создаёт банковскую операцию для тестирования. */
	private BankOperation operation(Type type, String merchant, String mcc, String description) {

		Integer sourceAccountId = switch (type) {
			case PURCHASE, TRANSFER -> 1;
			case REFUND, TOP_UP -> null;
		};

		Integer destinationAccountId = switch (type) {
			case PURCHASE -> null;
			case REFUND, TOP_UP, TRANSFER -> 2;
		};

		return new BankOperation(
				"test-operation",
				new BigDecimal("100.00"),
				type,
				LocalDateTime.of(2026, 12, 15, 12, 0),
				sourceAccountId,
				destinationAccountId,
				merchant,
				mcc,
				description);
	}
}
