INSERT INTO "user" (user_id, email, password_hash) VALUES
    (101, 'transaction-owner@example.com', 'unused'),
    (102, 'transaction-other@example.com', 'unused');

INSERT INTO budget (budget_id, user_id, month, total_amount) VALUES
    (101, 101, '2026-11-01', 500),
    (102, 102, '2026-11-01', 500),
    (103, 101, '2026-12-01', 500);

INSERT INTO category (category_id, budget_id, name, limit_type_id, limit_value) VALUES
    (101, 101, 'Food', 2, 100),
    (102, 101, 'Other', 2, 100),
    (103, 102, 'Foreign', 2, 100),
    (104, 103, 'Next month', 2, 100);

INSERT INTO transaction (transaction_id, user_id, budget_id, category_id, amount,
                         transaction_type_id, source_id, classification_method_id, transaction_date) VALUES
    (101, 101, 101, 101, 25, 1, 1, 1, '2026-11-01 00:00:00'),
    (102, 101, 101, 101, 25, 1, 1, 1, '2026-11-30 23:59:59'),
    (103, 101, 101, 101, 25, 1, 1, 1, '2026-11-30 23:59:59'),
    (104, 102, 102, 103, 25, 1, 1, 1, '2026-11-30 23:59:59'),
    (105, 101, 101, 102, 25, 1, 1, 1, '2026-11-30 23:59:59'),
    (106, 101, 101, 101, 25, 2, 1, 1, '2026-11-30 23:59:59'),
    (107, 101, 103, NULL, 25, 1, 1, 1, '2026-12-01 00:00:00');
