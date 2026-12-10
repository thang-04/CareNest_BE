-- AUTH-20 (Thắng chốt 09/12/2026): PHT mặc định quản lý kho và kiểm thực ở điểm trường mình được phân công,
-- như MEAL_COUNT_CONFIRM; HT vẫn thu hồi từng người hoặc nâng phạm vi lên cả trường.
INSERT INTO permission_grants (role, permission_code) VALUES
    ('VICE_PRINCIPAL', 'STOCK_MANAGE'),
    ('VICE_PRINCIPAL', 'FOOD_SAFETY_APPROVE')
ON CONFLICT DO NOTHING;
