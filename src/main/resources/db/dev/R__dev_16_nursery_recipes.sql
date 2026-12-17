-- Bộ dữ liệu dev: định lượng món và cấu hình dinh dưỡng cho nhóm nhà trẻ ag-0 (3–12 tháng), ag-1 (13–24 tháng).
-- Chạy sau R__dev_02_catalog.sql (công thức ag-2) và migration tạo nhóm tuổi. Trước đây là bản vá tay sau mỗi lần dựng DB.
-- Quy tắc: định lượng ag-1 = ag-2 × 0.85, ag-0 = ag-2 × 0.55; cấu hình ag-1 dùng nguyên chuẩn nhà trẻ của ag-2,
-- ag-0 lấy chuẩn ag-2 × 0.55 cho năng lượng và vi chất (ước tính demo, chưa có văn bản riêng cho 3–12 tháng).
-- Idempotent: bỏ qua dòng đã có, không ghi đè số đã sửa tay.


WITH ag AS (
  SELECT (SELECT id FROM age_groups WHERE code = 'ag-2') AS src,
         (SELECT id FROM age_groups WHERE code = 'ag-1') AS ag1,
         (SELECT id FROM age_groups WHERE code = 'ag-0') AS ag0
), targets AS (
  SELECT ag1 AS tgt, 0.85::numeric AS f FROM ag
  UNION ALL SELECT ag0, 0.55 FROM ag
)
INSERT INTO dish_ingredients (dish_id, food_id, age_group_id, grams_per_child)
SELECT di.dish_id, di.food_id, t.tgt, GREATEST(round(di.grams_per_child * t.f, 2), 0.01)
FROM dish_ingredients di
JOIN ag ON di.age_group_id = ag.src
CROSS JOIN targets t
ON CONFLICT (dish_id, food_id, age_group_id) DO NOTHING;

-- Cấu hình: chép dòng ag-2 cùng ngày hiệu lực, đổi nhóm tuổi; ag-0 nhân 0.55 phần năng lượng và vi chất.
INSERT INTO age_group_meal_configs (
  age_group_id, effective_from, meal_price, kcal_min, kcal_max,
  protein_pct_min, protein_pct_max, lipid_pct_min, lipid_pct_max, glucid_pct_min, glucid_pct_max, norm_basis,
  created_by, updated_by, created_at, updated_at,
  morning_kcal_pct_min, morning_kcal_pct_max, lunch_kcal_pct_min, lunch_kcal_pct_max, afternoon_kcal_pct_min, afternoon_kcal_pct_max,
  daily_kcal_max, daily_kcal_min,
  calcium_min, phosphorus_min, iron_min, vitamin_a_min, vitamin_b1_min, vitamin_b2_min, vitamin_pp_min, vitamin_c_min,
  service_fee, applied_protein_pct, applied_lipid_pct, applied_glucid_pct, budget_tolerance_pct,
  morning_price, lunch_price, afternoon_price)
SELECT t.tgt, c.effective_from, c.meal_price, round(c.kcal_min * t.f, 2), round(c.kcal_max * t.f, 2),
  c.protein_pct_min, c.protein_pct_max, c.lipid_pct_min, c.lipid_pct_max, c.glucid_pct_min, c.glucid_pct_max,
  CASE WHEN t.f = 1 THEN c.norm_basis
       ELSE 'Ước tính demo cho nhóm 3–12 tháng: bằng 55% chuẩn nhóm 25–36 tháng (chưa có văn bản chuẩn riêng)' END,
  c.created_by, c.updated_by, now(), now(),
  c.morning_kcal_pct_min, c.morning_kcal_pct_max, c.lunch_kcal_pct_min, c.lunch_kcal_pct_max, c.afternoon_kcal_pct_min, c.afternoon_kcal_pct_max,
  round(c.daily_kcal_max * t.f, 2), round(c.daily_kcal_min * t.f, 2),
  round(c.calcium_min * t.f, 3), round(c.phosphorus_min * t.f, 3), round(c.iron_min * t.f, 3), round(c.vitamin_a_min * t.f, 3),
  round(c.vitamin_b1_min * t.f, 3), round(c.vitamin_b2_min * t.f, 3), round(c.vitamin_pp_min * t.f, 3), round(c.vitamin_c_min * t.f, 3),
  c.service_fee, c.applied_protein_pct, c.applied_lipid_pct, c.applied_glucid_pct, c.budget_tolerance_pct,
  c.morning_price, c.lunch_price, c.afternoon_price
FROM age_group_meal_configs c
JOIN age_groups s ON s.id = c.age_group_id AND s.code = 'ag-2'
CROSS JOIN (SELECT id AS tgt, CASE code WHEN 'ag-1' THEN 1.0 ELSE 0.55 END::numeric AS f
            FROM age_groups WHERE code IN ('ag-0', 'ag-1')) t
WHERE NOT EXISTS (SELECT 1 FROM age_group_meal_configs x WHERE x.age_group_id = t.tgt AND x.effective_from = c.effective_from);

UPDATE age_groups SET nutrition_enabled = true, updated_at = now() WHERE code IN ('ag-0', 'ag-1') AND NOT nutrition_enabled;
