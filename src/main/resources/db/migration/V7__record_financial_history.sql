-- История фиксирует сохраненные финансовые данные, а не технические поля и производные суммы.
-- Снимок имеет стабильный HTTP-контракт и не включает внешние банковские ID,
-- реквизиты доступа и ключи идемпотентности.
CREATE FUNCTION financial_history_snapshot(entity_type TEXT, data JSONB)
RETURNS JSONB
LANGUAGE sql
IMMUTABLE
STRICT
AS $$
    SELECT CASE entity_type
        WHEN 'BUDGET' THEN jsonb_build_object(
            'month', LEFT(data->>'month', 7),
            'totalAmount', data->'total_amount')
        WHEN 'CATEGORY' THEN jsonb_build_object(
            'budgetId', data->'budget_id',
            'name', data->'name',
            'limitTypeId', data->'limit_type_id',
            'limitValue', data->'limit_value')
        WHEN 'TRANSACTION' THEN jsonb_build_object(
            'budgetId', data->'budget_id',
            'categoryId', data->'category_id',
            'amount', data->'amount',
            'transactionTypeId', data->'transaction_type_id',
            'classificationMethodId', data->'classification_method_id',
            'sourceId', data->'source_id',
            'sourceAccountId', data->'source_account_id',
            'destinationAccountId', data->'destination_account_id',
            'transactionDate', data->'transaction_date')
        WHEN 'GOAL' THEN jsonb_build_object(
            'title', data->'title',
            'targetAmount', data->'target_amount',
            'currentAmount', data->'current_amount',
            'deadline', data->'deadline',
            'statusId', data->'status_id')
        WHEN 'GOAL_CONTRIBUTION' THEN jsonb_build_object(
            'goalId', data->'goal_id',
            'amount', data->'amount')
    END;
$$;

-- Один обработчик для существующих финансовых таблиц. TG_ARGV[0] — тип сущности,
-- TG_ARGV[1] — имя ее первичного ключа. Запись является частью исходной транзакции.
CREATE FUNCTION record_financial_history()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    before_row JSONB;
    after_row JSONB;
    data JSONB;
    before_values JSONB;
    after_values JSONB;
    -- ID источника BANK_IMPORT закреплен справочником в V1.
    bank_import_source CONSTANT INT := 1;
    history_type TEXT := TG_ARGV[0];
    history_action TEXT;
    owner_id INT;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        before_row := to_jsonb(OLD);
    END IF;
    IF TG_OP <> 'DELETE' THEN
        after_row := to_jsonb(NEW);
    END IF;

    before_values := financial_history_snapshot(history_type, before_row);
    after_values := financial_history_snapshot(history_type, after_row);

    -- Повторное сохранение тех же бизнес-полей не создает запись.
    -- JSONB сравнивает числовые значения, а не текстовое представление суммы.
    IF before_values IS NOT DISTINCT FROM after_values THEN
        RETURN NULL;
    END IF;

    data := COALESCE(after_row, before_row);
    CASE history_type
        WHEN 'CATEGORY' THEN
            SELECT b.user_id INTO owner_id
            FROM budget b WHERE b.budget_id = (data->>'budget_id')::INT;
        WHEN 'GOAL_CONTRIBUTION' THEN
            SELECT g.user_id INTO owner_id
            FROM savings_goal g WHERE g.goal_id = (data->>'goal_id')::INT;
        ELSE
            owner_id := (data->>'user_id')::INT;
    END CASE;

    history_action := CASE
        WHEN TG_OP = 'INSERT' AND history_type = 'TRANSACTION'
            AND (data->>'source_id')::INT = bank_import_source THEN 'IMPORT'
        WHEN TG_OP = 'INSERT' AND history_type = 'GOAL_CONTRIBUTION' THEN 'CONTRIBUTION'
        WHEN TG_OP = 'INSERT' THEN 'CREATE'
        ELSE TG_OP
    END;

    -- При каскадном удалении пользователя история также удаляется.
    -- Не добавляем записи для уже удаленного владельца.
    INSERT INTO change_history (user_id, entity_type, entity_id, action, old_values, new_values, created_at)
    SELECT u.user_id, history_type, (data->>(TG_ARGV[1]))::INT, history_action,
           before_values::JSON, after_values::JSON, clock_timestamp() AT TIME ZONE 'UTC'
    FROM "user" u
    WHERE u.user_id = owner_id;

    RETURN NULL;
END;
$$;

CREATE TRIGGER trg_history_budget
AFTER INSERT OR UPDATE OR DELETE ON budget
FOR EACH ROW EXECUTE FUNCTION record_financial_history('BUDGET', 'budget_id');

CREATE TRIGGER trg_history_category
AFTER INSERT OR UPDATE OR DELETE ON category
FOR EACH ROW EXECUTE FUNCTION record_financial_history('CATEGORY', 'category_id');

CREATE TRIGGER trg_history_transaction
AFTER INSERT OR UPDATE OR DELETE ON transaction
FOR EACH ROW EXECUTE FUNCTION record_financial_history('TRANSACTION', 'transaction_id');

CREATE TRIGGER trg_history_goal
AFTER INSERT OR UPDATE OR DELETE ON savings_goal
FOR EACH ROW EXECUTE FUNCTION record_financial_history('GOAL', 'goal_id');

CREATE TRIGGER trg_history_contribution
AFTER INSERT ON goal_contribution
FOR EACH ROW EXECUTE FUNCTION record_financial_history('GOAL_CONTRIBUTION', 'contribution_id');

-- Поддерживает выборку истории владельца в порядке от новых событий к старым.
CREATE INDEX idx_change_history_user_created
    ON change_history (user_id, created_at DESC, history_id DESC);
