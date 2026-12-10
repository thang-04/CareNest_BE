-- D28: Java ghi thẳng edu_plan_documents + edu_week_plans (không qua view edu_week_plan_docs) ⇒ kế hoạch tuần mới
-- tự nối kế hoạch chủ đề cùng lớp, kế hoạch tổ, chủ đề (trước do trigger của view làm)
CREATE FUNCTION edu_fill_week_theme_plan() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.theme_plan_id IS NULL THEN
        SELECT t.id INTO NEW.theme_plan_id
        FROM edu_plan_documents w
        JOIN edu_plan_documents t ON t.doc_type = 'THEME' AND t.classroom_id = w.classroom_id
            AND t.team_plan_id = w.team_plan_id AND t.theme_id = w.theme_id
        WHERE w.id = NEW.id;
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER trg_edu_week_plans_theme_plan BEFORE INSERT ON edu_week_plans
    FOR EACH ROW EXECUTE FUNCTION edu_fill_week_theme_plan();
