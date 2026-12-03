-- NUT-38: giá suất theo từng bữa; để trống cả ba = định mức cũ chỉ có giá suất cả ngày (meal_price)
ALTER TABLE age_group_meal_configs ADD COLUMN morning_price NUMERIC(12, 2);
ALTER TABLE age_group_meal_configs ADD COLUMN lunch_price NUMERIC(12, 2);
ALTER TABLE age_group_meal_configs ADD COLUMN afternoon_price NUMERIC(12, 2);
ALTER TABLE age_group_meal_configs ADD CONSTRAINT ck_age_group_meal_configs_session_prices
    CHECK ((morning_price IS NULL OR morning_price >= 0)
        AND (lunch_price IS NULL OR lunch_price >= 0)
        AND (afternoon_price IS NULL OR afternoon_price >= 0));
