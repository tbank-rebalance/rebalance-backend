-- Банковские идентификаторы операций сравниваются в пределах пользователя и источника.
CREATE UNIQUE INDEX uq_transaction_user_source_external_idx
    ON transaction (user_id, source_id, external_transaction_id)
    WHERE external_transaction_id IS NOT NULL;

DROP INDEX uq_transaction_external_idx;
