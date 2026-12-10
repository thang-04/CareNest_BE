-- HLT-06: một thực phẩm có nhiều chất dị ứng (quan hệ N–N với danh mục 9 chất cố định) ⇒ trả lại bảng nối food_allergens
-- thay cho chuỗi mã cách dấu phẩy foods.allergen_codes (V83). Danh mục chất là enum Allergen nên lưu mã kèm CHECK.
CREATE TABLE food_allergens (
    food_id       BIGINT      NOT NULL REFERENCES foods (id) ON DELETE CASCADE,
    allergen_code VARCHAR(20) NOT NULL,
    CONSTRAINT food_allergens_pkey PRIMARY KEY (food_id, allergen_code),
    CONSTRAINT ck_food_allergens_code CHECK (
        allergen_code IN ('SHRIMP', 'CRAB', 'FISH', 'EGG', 'COW_MILK', 'PEANUT', 'SOY', 'WHEAT', 'SESAME'))
);
CREATE INDEX idx_food_allergens_code ON food_allergens (allergen_code);

INSERT INTO food_allergens (food_id, allergen_code)
SELECT DISTINCT f.id, btrim(a.code)
FROM foods f
CROSS JOIN LATERAL unnest(string_to_array(f.allergen_codes, ',')) AS a (code)
WHERE btrim(a.code) <> '';

ALTER TABLE foods DROP COLUMN allergen_codes;
