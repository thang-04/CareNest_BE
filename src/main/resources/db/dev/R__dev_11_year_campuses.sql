-- Dữ liệu dev: danh sách điểm trường của từng năm học kèm thông tin riêng của năm (V151, V152, Cần chốt 22/10/2026).
-- Năm đã kết thúc do R__dev_06_year_history.sql ghi, năm còn mở dùng cả danh mục; chạy lại không nhân đôi.
INSERT INTO school_year_campus_members (school_year_id, campus_id, code, name, short_name, address, phone, status)
SELECT y.id, c.id, c.code, c.name, c.short_name, c.address, c.phone, c.status
FROM school_years y
CROSS JOIN campuses c
WHERE y.status <> 'CLOSED'
ON CONFLICT DO NOTHING;
