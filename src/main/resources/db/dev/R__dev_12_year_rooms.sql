-- Dữ liệu dev: phòng / phòng ban riêng của từng năm (V154, Cần chốt 19/11/2026).
-- Năm đã kết thúc do R__dev_06_year_history.sql ghi; năm còn mở nhận thông tin hiện hành. Chạy lại không ghi đè cấu
-- hình đã sửa.
INSERT INTO school_year_room_members (school_year_id, room_id, campus_id, code, name, room_type, capacity,
                                      manager_user_id, status, note)
SELECT y.id, r.id, r.campus_id, r.code, r.name, r.room_type, r.capacity,
       r.manager_user_id, r.status, r.note
FROM school_years y
CROSS JOIN rooms r
WHERE y.status <> 'CLOSED' AND r.deleted_at IS NULL AND r.status <> 'DELETED'
ON CONFLICT DO NOTHING;
