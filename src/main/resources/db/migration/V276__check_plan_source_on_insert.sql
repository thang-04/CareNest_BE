-- V269: luật "phiên bản 1 không có nguồn, bản sau phải có nguồn" chặn nhầm khi xóa cả chuỗi phiên bản năm/tổ
CREATE OR REPLACE FUNCTION edu_check_age_plan() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    doc edu_plan_documents;
    yr bigint; ag bigint; dis boolean; src bigint;
BEGIN
    SELECT * INTO doc FROM edu_plan_documents WHERE id = NEW.id;
    IF NOT FOUND OR doc.doc_type NOT IN ('YEAR', 'TEAM') THEN RETURN NULL; END IF;
    IF doc.doc_type = 'YEAR' THEN
        SELECT school_year_id, age_group_id, disabled INTO yr, ag, dis FROM edu_year_plans WHERE id = doc.id;
    ELSE
        SELECT school_year_id, age_group_id, disabled, year_plan_id INTO yr, ag, dis, src
        FROM edu_team_plans WHERE id = doc.id;
    END IF;
    IF yr IS NULL THEN RETURN NULL; END IF;  -- view chèn dòng chung trước, dòng năm/tổ sau: kiểm khi dòng sau vào
    -- Chỉ kiểm lúc tạo: xóa bản nguồn làm khóa ngoại đặt source_id = NULL ở bản sau (xóa cả chuỗi phiên bản)
    IF TG_OP = 'INSERT' AND (doc.version_no = 1) <> (doc.source_id IS NULL) THEN
        RAISE check_violation USING MESSAGE = 'Phiên bản 1 không có nguồn, phiên bản sau phải có nguồn';
    END IF;
    IF doc.doc_type = 'YEAR' AND doc.status <> 'APPROVED'
            AND EXISTS (SELECT 1 FROM edu_team_plans t WHERE t.year_plan_id = doc.id) THEN
        RAISE foreign_key_violation USING MESSAGE = 'Kế hoạch năm học đang là nguồn của kế hoạch tổ';
    END IF;
    IF dis THEN RETURN NULL; END IF;
    PERFORM pg_advisory_xact_lock(hashtext(doc.doc_type || ':' || yr || ':' || ag));
    IF EXISTS (SELECT 1 FROM edu_plan_documents o
               JOIN (SELECT id, school_year_id, age_group_id, disabled FROM edu_year_plans
                     UNION ALL SELECT id, school_year_id, age_group_id, disabled FROM edu_team_plans) p ON p.id = o.id
               WHERE o.doc_type = doc.doc_type AND o.id <> doc.id AND NOT p.disabled
                 AND p.school_year_id = yr AND p.age_group_id = ag
                 AND ((o.status <> 'APPROVED' AND doc.status <> 'APPROVED') OR o.version_no = doc.version_no)) THEN
        RAISE unique_violation USING MESSAGE = 'Đã có bản đang soạn hoặc trùng phiên bản của nhóm tuổi trong năm học';
    END IF;
    IF EXISTS (SELECT 1 FROM edu_plan_documents o
               JOIN (SELECT id, disabled FROM edu_year_plans UNION ALL SELECT id, disabled FROM edu_team_plans) p
                 ON p.id = o.id
               WHERE o.doc_type = doc.doc_type AND o.code = doc.code AND o.id <> doc.id AND NOT p.disabled) THEN
        RAISE unique_violation USING MESSAGE = 'Mã kế hoạch đã được dùng';
    END IF;
    IF doc.doc_type = 'TEAM' AND NOT EXISTS (
            SELECT 1 FROM edu_year_plans y JOIN edu_plan_documents yd ON yd.id = y.id
            WHERE y.id = src AND yd.status = 'APPROVED' AND y.school_year_id = yr AND y.age_group_id = ag) THEN
        RAISE foreign_key_violation USING
            MESSAGE = 'Nguồn của kế hoạch tổ phải là kế hoạch năm học đã ban hành cùng năm, nhóm tuổi';
    END IF;
    RETURN NULL;
END $$;
