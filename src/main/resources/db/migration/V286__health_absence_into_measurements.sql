-- Thiết kế 16 bảng (Giáp, 12/12/2026): trẻ vắng khám/cân đo khi đóng đợt (HLT-13) thành dòng health_measurements có
-- absent = true: không số đo, không công bố; ngày = ngày đóng đợt (giờ Việt Nam), người = người đóng (tự đóng: null).
ALTER TABLE health_measurements
    ADD COLUMN absent BOOLEAN NOT NULL DEFAULT false,
    ALTER COLUMN measured_by DROP NOT NULL;

ALTER TABLE health_measurements
    DROP CONSTRAINT ck_health_measurements_published,
    DROP CONSTRAINT ck_health_measurements_values;

ALTER TABLE health_measurements
    ADD CONSTRAINT ck_health_measurements_published
        CHECK (absent OR (exam_status IS NOT DISTINCT FROM 'DRAFT') = (published_at IS NULL)),
    ADD CONSTRAINT ck_health_measurements_values
        CHECK (absent OR exam_status IS NOT DISTINCT FROM 'DRAFT' OR (height_cm IS NOT NULL AND weight_kg IS NOT NULL)),
    ADD CONSTRAINT ck_health_measurements_measured_by CHECK (absent OR measured_by IS NOT NULL),
    ADD CONSTRAINT ck_health_measurements_absent CHECK (
        NOT absent OR (height_cm IS NULL AND weight_kg IS NULL AND head_circumference_cm IS NULL AND exam IS NULL
                       AND published_at IS NULL));

-- Mỗi ngày một số đo/một phiếu cho trẻ (V187) chỉ tính dòng có đo; dòng vắng không chiếm ngày
DROP INDEX uk_health_measurements_child_date_round;
DROP INDEX uk_health_measurements_child_date_exam;
CREATE UNIQUE INDEX uk_health_measurements_child_date_round ON health_measurements (child_id, date)
    WHERE exam_status IS NULL AND NOT absent;
CREATE UNIQUE INDEX uk_health_measurements_child_date_exam ON health_measurements (child_id, date)
    WHERE exam_status IS NOT NULL AND NOT absent;

INSERT INTO health_measurements (child_id, campaign_id, classroom_id, date, measured_by, absent, created_at, updated_at)
SELECT a.child_id,
       a.campaign_id,
       a.classroom_id,
       COALESCE((c.closed_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date, c.end_date),
       c.closed_by,
       true,
       COALESCE(c.closed_at, now()),
       COALESCE(c.closed_at, now())
FROM health_check_absences a
JOIN health_check_campaigns c ON c.id = a.campaign_id;

DROP TABLE health_check_absences;
