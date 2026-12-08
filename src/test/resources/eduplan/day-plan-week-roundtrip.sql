-- Kiểm V239 trên DB tạm có ít nhất một giáo án. Giao dịch luôn được hoàn tác.
BEGIN;
DO $$
DECLARE
    sample edu_day_plan_weeks;
    original jsonb;
    weekly jsonb := '{"week":{"prep":{"teacher":"Giấy màu"}},"days":[{"date":"2026-12-07"},
        {"sections":{"hoc":{"aims":"Phân biệt màu"}}},{}],"dayGoals":[[],[12],[]],
        "grid":{"hoc":{"days":["","Vẽ",""],"allWeek":false}},"picks":{"hoc.1":[{"id":"p","goalIds":[12]}],
        "hoc.all":[]},"unlinked":{"hoc.1":true}}';
    old_version bigint;
    attachment edu_week_resource_attachments;
    item bigint;
BEGIN
    SELECT * INTO STRICT sample FROM edu_day_plan_weeks ORDER BY id LIMIT 1 FOR UPDATE;
    original := sample.content;
    old_version := sample.version;
    IF edu_split_day_week('{"days":[{},{"date":"2026-12-08","sections":{"hoc":{"rows":[
        {"id":"r1","title":"Ổn định tổ chức","teacher":"","child":"","note":""}]}}}]}')->'days' <> '{}'::jsonb THEN
        RAISE EXCEPTION 'Khung tiến hành mặc định không phải giáo án đã soạn';
    END IF;
    UPDATE edu_day_plan_weeks SET content=weekly,version=version+1 WHERE id=sample.id AND version=old_version;
    IF NOT FOUND THEN RAISE EXCEPTION 'Chưa khóa và cập nhật được tuần'; END IF;
    IF (SELECT content FROM edu_day_plan_weeks WHERE id=sample.id) IS DISTINCT FROM weekly THEN
        RAISE EXCEPTION 'Tách/gộp làm thay đổi JSON tuần';
    END IF;
    IF NOT EXISTS (SELECT FROM edu_day_plans WHERE classroom_id=sample.classroom_id
            AND team_plan_id=sample.team_plan_id AND day_date=sample.week_start+1
            AND content->'day'->'sections'->'hoc'->>'aims'='Phân biệt màu'
            AND content->'picks' ? 'hoc.1' AND content->'goals'='[12]') THEN
        RAISE EXCEPTION 'Thiếu nội dung, mục tiêu hoặc hoạt động của thứ Ba';
    END IF;
    IF EXISTS (SELECT FROM edu_day_plans WHERE classroom_id=sample.classroom_id AND team_plan_id=sample.team_plan_id
            AND day_date BETWEEN sample.week_start AND sample.week_start+4
            AND content->'weekPart' IS DISTINCT FROM (SELECT content->'weekPart' FROM edu_day_plans WHERE id=sample.id)) THEN
        RAISE EXCEPTION 'Phần tuần không đồng nhất';
    END IF;
    UPDATE edu_day_plan_weeks SET content='{"week":{"prep":"Dùng lại"}}',version=version+1 WHERE id=sample.id;
    IF (SELECT content FROM edu_day_plan_weeks WHERE id=sample.id) IS DISTINCT FROM '{"week":{"prep":"Dùng lại"}}'::jsonb
            OR EXISTS (SELECT FROM edu_day_plans WHERE classroom_id=sample.classroom_id AND team_plan_id=sample.team_plan_id
                AND day_date BETWEEN sample.week_start AND sample.week_start+4 AND content ? 'day') THEN
        RAISE EXCEPTION 'Nháp chỉ có phần chung phải giữ ID và có 0 ngày đã soạn';
    END IF;
    IF EXISTS (SELECT FROM edu_day_plans d WHERE classroom_id=sample.classroom_id AND team_plan_id=sample.team_plan_id
            AND day_date BETWEEN sample.week_start+1 AND sample.week_start+4
            AND NOT EXISTS (SELECT FROM edu_resource_attachments a WHERE a.day_plan_id=d.id)) THEN
        RAISE EXCEPTION 'Còn dòng ngày trống không có học liệu';
    END IF;
    SELECT id INTO STRICT item FROM edu_resource_items ORDER BY id LIMIT 1;
    INSERT INTO edu_week_resource_attachments(day_plan_id,activity_key,activity_label,item_id,sort_order,created_by,created_at)
    VALUES(sample.id,(sample.week_start+4)::text||'#goc','Góc',item,0,sample.created_by,now()) RETURNING * INTO attachment;
    IF NOT EXISTS (SELECT FROM edu_resource_attachments a JOIN edu_day_plans d ON d.id=a.day_plan_id
            WHERE a.id=attachment.id AND d.day_date=sample.week_start+4) THEN RAISE EXCEPTION 'Học liệu sai ngày'; END IF;
    UPDATE edu_week_resource_attachments SET sort_order=3 WHERE id=attachment.id;
    IF (SELECT sort_order FROM edu_resource_attachments WHERE id=attachment.id) <> 3 THEN RAISE EXCEPTION 'Sai thứ tự học liệu'; END IF;
    DELETE FROM edu_week_resource_attachments WHERE id=attachment.id;
    DELETE FROM edu_day_plan_weeks WHERE id=sample.id;
    IF EXISTS (SELECT FROM edu_day_plans WHERE classroom_id=sample.classroom_id AND team_plan_id=sample.team_plan_id
            AND day_date BETWEEN sample.week_start AND sample.week_start+4) THEN RAISE EXCEPTION 'Còn ngày sau khi xóa tuần'; END IF;
    INSERT INTO edu_day_plan_weeks(doc_key,classroom_id,team_plan_id,theme_id,week_start,created_by,updated_by,content)
    VALUES(sample.doc_key,sample.classroom_id,sample.team_plan_id,sample.theme_id,sample.week_start,
        sample.created_by,sample.updated_by,original) RETURNING * INTO sample;
    IF (SELECT content FROM edu_day_plan_weeks WHERE id=sample.id) IS DISTINCT FROM original THEN
        RAISE EXCEPTION 'Tạo lại bản tuần sai nội dung';
    END IF;
END $$;
ROLLBACK;
