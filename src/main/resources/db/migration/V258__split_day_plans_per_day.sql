-- EDU-98: một dòng cho mỗi ngày. Dòng thứ Hai giữ ID của tuần và bản nháp chỉ có phần chung.
ALTER TABLE edu_day_plans DROP CONSTRAINT uq_edu_day_plans_class,
    ADD COLUMN day_date date,
    ADD COLUMN week_last_author_id bigint REFERENCES user_accounts(id),
    ALTER COLUMN doc_key TYPE varchar(82);
UPDATE edu_day_plans SET day_date=week_start, week_last_author_id=last_author_id;
ALTER TABLE edu_day_plans ALTER COLUMN day_date SET NOT NULL,
    ADD CHECK (day_date BETWEEN week_start AND week_start + 4),
    ADD UNIQUE (classroom_id, team_plan_id, day_date);

-- Mỗi trường trả về đường dẫn trong JSON tuần và trường tương ứng của ngày.
CREATE FUNCTION edu_day_fields(w jsonb)
RETURNS TABLE (idx integer, week_path text[], day_path text[], val jsonb)
LANGUAGE sql IMMUTABLE AS $$
    SELECT i::int-1, ARRAY[k,(i-1)::text], ARRAY[dst], v
    FROM (VALUES ('days','day'), ('dayGoals','goals')) a(k,dst)
    CROSS JOIN LATERAL jsonb_array_elements(CASE WHEN jsonb_typeof(w->k)='array' THEN w->k ELSE '[]' END)
        WITH ORDINALITY e(v,i) WHERE i<=5
    UNION ALL
    SELECT i::int-1, ARRAY['grid',r.key,'days',(i-1)::text], ARRAY['grid',r.key], v
    FROM jsonb_each(CASE WHEN jsonb_typeof(w->'grid')='object' THEN w->'grid' ELSE '{}' END) r
    CROSS JOIN LATERAL jsonb_array_elements(CASE WHEN jsonb_typeof(r.value->'days')='array'
        THEN r.value->'days' ELSE '[]' END) WITH ORDINALITY e(v,i) WHERE i<=5
    UNION ALL
    SELECT right(r.key,1)::int, ARRAY[k,r.key], ARRAY[k,r.key], r.value
    FROM (VALUES ('picks'),('unlinked')) a(k)
    CROSS JOIN LATERAL jsonb_each(CASE WHEN jsonb_typeof(w->k)='object' THEN w->k ELSE '{}' END) r
    WHERE r.key ~ '[.][0-4]$'
$$;

-- Giữ khung rỗng (ngày, ID giao diện, ô để trống) để đọc lại đúng vị trí và độ dài mảng.
CREATE FUNCTION edu_day_has_input(v jsonb) RETURNS boolean LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
    CASE jsonb_typeof(v)
        WHEN 'object' THEN RETURN EXISTS (SELECT FROM jsonb_each(v) e
            WHERE key NOT IN ('date','id') AND NOT (key='title' AND v ?| ARRAY['teacher','child','note'])
                AND edu_day_has_input(value));
        WHEN 'array' THEN RETURN EXISTS (SELECT FROM jsonb_array_elements(v) e WHERE edu_day_has_input(e));
        WHEN 'string' THEN RETURN btrim(v #>> '{}') <> '';
        ELSE RETURN v IS NOT NULL AND v <> 'null'::jsonb;
    END CASE;
END $$;

CREATE FUNCTION edu_split_day_week(w jsonb) RETURNS jsonb LANGUAGE plpgsql IMMUTABLE AS $$
DECLARE
    shared jsonb := w;
    layout jsonb := '{}';
    entry record;
    parts jsonb := '{}';
    f record;
    part jsonb;
    k text;
BEGIN
    FOR f IN SELECT * FROM edu_day_fields(w) LOOP
        IF NOT edu_day_has_input(f.val) THEN CONTINUE; END IF;
        shared := jsonb_set(shared, f.week_path, 'null');
        k := f.idx::text;
        part := coalesce(parts->k, '{}');
        IF cardinality(f.day_path)=2 AND NOT part ? f.day_path[1] THEN
            part := part || jsonb_build_object(f.day_path[1], '{}'::jsonb);
        END IF;
        parts := jsonb_set(parts, ARRAY[k], jsonb_set(part, f.day_path, f.val));
    END LOOP;
    -- Riêng dòng thứ Hai giữ hình dạng các mảng cũ, cả trường thiếu, null và ô trống.
    FOREACH k IN ARRAY ARRAY['days','dayGoals'] LOOP
        IF shared ? k THEN
            layout := layout || jsonb_build_object(k,shared->k);
            shared := shared - k;
        END IF;
    END LOOP;
    IF jsonb_typeof(shared->'grid')='object' THEN
        FOR entry IN SELECT * FROM jsonb_each(shared->'grid') LOOP
            IF jsonb_typeof(entry.value)='object' AND entry.value ? 'days' THEN
                layout := jsonb_set(layout, '{grid}', coalesce(layout->'grid','{}')
                    || jsonb_build_object(entry.key,entry.value->'days'));
                shared := shared #- ARRAY['grid',entry.key,'days'];
            END IF;
        END LOOP;
    END IF;
    FOREACH k IN ARRAY ARRAY['picks','unlinked'] LOOP
        IF jsonb_typeof(shared->k)='object' THEN
            FOR entry IN SELECT * FROM jsonb_each(shared->k) WHERE key ~ '[.][0-4]$' LOOP
                layout := jsonb_set(layout, ARRAY[k], coalesce(layout->k,'{}')
                    || jsonb_build_object(entry.key,entry.value));
                shared := shared #- ARRAY[k,entry.key];
            END LOOP;
        END IF;
    END LOOP;
    RETURN jsonb_build_object('weekPart',shared,'weekShape',layout,'days',parts);
END $$;

CREATE FUNCTION edu_merge_day_week(parts jsonb) RETURNS jsonb LANGUAGE plpgsql IMMUTABLE AS $$
DECLARE
    w jsonb := parts->'0'->'weekPart';
    layout jsonb := parts->'0'->'weekShape';
    f record;
    v jsonb;
    k text;
BEGIN
    w := w || (layout - ARRAY['grid','picks','unlinked']);
    FOR f IN SELECT * FROM jsonb_each(layout->'grid') LOOP
        w := jsonb_set(w, ARRAY['grid',f.key,'days'], f.value);
    END LOOP;
    FOREACH k IN ARRAY ARRAY['picks','unlinked'] LOOP
        IF layout ? k THEN w := jsonb_set(w,ARRAY[k],(w->k) || (layout->k)); END IF;
    END LOOP;
    FOR f IN SELECT * FROM edu_day_fields(w) LOOP
        v := (parts->(f.idx::text)) #> f.day_path;
        IF v IS NOT NULL THEN w := jsonb_set(w, f.week_path, v); END IF;
    END LOOP;
    RETURN w;
END $$;

CREATE FUNCTION edu_write_day_rows(base edu_day_plans, weekly_content jsonb) RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    split jsonb := edu_split_day_week(weekly_content);
    daily edu_day_plans;
    previous_id bigint;
    day_part jsonb;
    i integer;
BEGIN
    FOR i IN 0..4 LOOP
        SELECT d.id INTO previous_id FROM edu_day_plans d WHERE d.classroom_id=base.classroom_id
            AND d.team_plan_id=base.team_plan_id AND d.day_date=base.week_start+i;
        day_part := split->'days'->(i::text);
        IF i>0 AND day_part IS NULL AND NOT EXISTS (SELECT FROM edu_resource_attachments a
                WHERE a.day_plan_id IN (base.id,previous_id) AND left(a.activity_key,10)=(base.week_start+i)::text) THEN
            IF previous_id IS NOT NULL THEN DELETE FROM edu_day_plans WHERE id=previous_id; END IF;
            CONTINUE;
        END IF;
        daily := base;
        daily.id := CASE WHEN i=0 THEN base.id ELSE coalesce(previous_id,nextval('edu_class_doc_id_seq')) END;
        daily.doc_key := base.doc_key || '_' || i;
        daily.day_date := base.week_start+i;
        daily.content := coalesce(day_part, '{}') || jsonb_build_object('weekPart',split->'weekPart');
        IF i=0 THEN daily.content := daily.content || jsonb_build_object('weekShape',split->'weekShape'); END IF;
        daily.week_last_author_id := CASE WHEN i=0 THEN base.last_author_id END;
        INSERT INTO edu_day_plans AS d SELECT daily.*
        ON CONFLICT (id) DO UPDATE SET doc_key=excluded.doc_key, content=excluded.content,
            status=excluded.status, approvals=excluded.approvals, history=excluded.history,
            sign_chain=excluded.sign_chain, source_doc_id=excluded.source_doc_id, review_round=excluded.review_round,
            applied_policy_revision=excluded.applied_policy_revision, completion_policy=excluded.completion_policy,
            print_snapshot=excluded.print_snapshot, completed_at=excluded.completed_at, updated_by=excluded.updated_by,
            updated_at=excluded.updated_at, version=excluded.version, week_last_author_id=excluded.week_last_author_id,
            last_author_id=CASE WHEN (d.content - 'weekShape') IS DISTINCT FROM (excluded.content - 'weekShape')
                THEN excluded.last_author_id
                ELSE d.last_author_id END;
    END LOOP;
END $$;

-- Giữ bản tuần để so sánh sau khi chuyển. Sai lệch sẽ hủy toàn bộ migration.
CREATE TEMP TABLE edu_old_day_weeks ON COMMIT DROP AS SELECT * FROM edu_day_plans;
DO $$
DECLARE
    w edu_day_plans;
BEGIN
    FOR w IN SELECT * FROM edu_old_day_weeks ORDER BY id LOOP
        PERFORM edu_write_day_rows(w,w.content);
    END LOOP;
END $$;

UPDATE edu_resource_attachments a SET day_plan_id=d.id
FROM edu_old_day_weeks w, edu_day_plans d
WHERE a.day_plan_id=w.id AND d.classroom_id=w.classroom_id AND d.team_plan_id=w.team_plan_id
    AND d.day_date=left(a.activity_key,10)::date;
DO $$
BEGIN
    IF EXISTS (SELECT FROM edu_resource_attachments a JOIN edu_day_plans d ON d.id=a.day_plan_id
        WHERE d.day_date<>left(a.activity_key,10)::date) THEN
        RAISE EXCEPTION 'Ngày gắn học liệu nằm ngoài tuần của giáo án';
    END IF;
END $$;

-- Lớp Java khóa dòng thứ Hai của view này. Các dòng trong tuần được ghi trong cùng giao dịch.
CREATE VIEW edu_day_plan_weeks AS
SELECT m.id, left(m.doc_key,-2)::varchar(80) AS doc_key, m.classroom_id, m.team_plan_id,
    m.theme_id, m.week_start, m.status,
    (SELECT edu_merge_day_week(jsonb_object_agg((d.day_date-d.week_start)::text,d.content))
        FROM edu_day_plans d WHERE d.classroom_id=m.classroom_id AND d.team_plan_id=m.team_plan_id
            AND d.day_date BETWEEN m.week_start AND m.week_start+4) AS content,
    m.approvals,m.history,m.sign_chain,m.source_doc_id,m.review_round,m.applied_policy_revision,
    m.completion_policy,m.print_snapshot,m.completed_at,m.created_by,m.week_last_author_id AS last_author_id,
    m.updated_by,m.created_at,m.updated_at,m.version
FROM edu_day_plans m WHERE m.day_date=m.week_start;

DO $$
BEGIN
    IF EXISTS (SELECT FROM edu_old_day_weeks o LEFT JOIN edu_day_plan_weeks w USING(id)
        WHERE w.content IS DISTINCT FROM o.content OR w.doc_key IS DISTINCT FROM o.doc_key) THEN
        RAISE EXCEPTION 'Tách giáo án ngày làm thay đổi bản tuần cũ';
    END IF;
END $$;

CREATE FUNCTION edu_write_day_week() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    base edu_day_plans;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        PERFORM 1 FROM edu_day_plans WHERE id=OLD.id AND version=OLD.version FOR UPDATE;
        IF NOT FOUND THEN RETURN NULL; END IF;
    END IF;
    IF TG_OP='DELETE' THEN
        DELETE FROM edu_day_plans WHERE classroom_id=OLD.classroom_id AND team_plan_id=OLD.team_plan_id
            AND day_date BETWEEN OLD.week_start AND OLD.week_start+4;
        RETURN OLD;
    END IF;
    IF TG_OP='INSERT' AND EXISTS (SELECT FROM edu_day_plans WHERE id=NEW.id
            OR (classroom_id=NEW.classroom_id AND team_plan_id=NEW.team_plan_id AND day_date=NEW.week_start)) THEN
        RAISE unique_violation USING MESSAGE='Giáo án của tuần này đã tồn tại';
    END IF;
    base := jsonb_populate_record(NULL::edu_day_plans,to_jsonb(NEW));
    PERFORM edu_write_day_rows(base,NEW.content);
    RETURN NEW;
END $$;
CREATE TRIGGER trg_edu_write_day_week INSTEAD OF INSERT OR UPDATE OR DELETE ON edu_day_plan_weeks
    FOR EACH ROW EXECUTE FUNCTION edu_write_day_week();

ALTER VIEW edu_day_plan_weeks ALTER id SET DEFAULT nextval('edu_class_doc_id_seq');
ALTER VIEW edu_day_plan_weeks ALTER status SET DEFAULT 'DRAFT';
ALTER VIEW edu_day_plan_weeks ALTER content SET DEFAULT '{}';
ALTER VIEW edu_day_plan_weeks ALTER approvals SET DEFAULT '[]';
ALTER VIEW edu_day_plan_weeks ALTER history SET DEFAULT '[]';
ALTER VIEW edu_day_plan_weeks ALTER review_round SET DEFAULT 0;
ALTER VIEW edu_day_plan_weeks ALTER version SET DEFAULT 0;
ALTER VIEW edu_day_plan_weeks ALTER created_at SET DEFAULT now();
ALTER VIEW edu_day_plan_weeks ALTER updated_at SET DEFAULT now();

-- Học liệu lưu FK đến đúng ngày. Các thao tác API vẫn xác định giáo án bằng ID tuần.
CREATE VIEW edu_week_resource_attachments AS
SELECT a.id, m.id AS day_plan_id, a.activity_key, a.activity_label, a.item_id, a.sort_order, a.created_by, a.created_at
FROM edu_resource_attachments a
JOIN edu_day_plans d ON d.id=a.day_plan_id
JOIN edu_day_plans m ON m.classroom_id=d.classroom_id AND m.team_plan_id=d.team_plan_id AND m.day_date=d.week_start;

CREATE FUNCTION edu_write_week_attachment() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    m edu_day_plans;
    target_date date;
    target_id bigint;
BEGIN
    IF TG_OP='DELETE' THEN
        DELETE FROM edu_resource_attachments WHERE id=OLD.id;
        RETURN OLD;
    END IF;
    SELECT * INTO STRICT m FROM edu_day_plans WHERE id=NEW.day_plan_id AND day_date=week_start FOR UPDATE;
    target_date := split_part(NEW.activity_key,'#',1)::date;
    IF target_date NOT BETWEEN m.week_start AND m.week_start+4 THEN
        RAISE EXCEPTION 'Ngày gắn học liệu nằm ngoài tuần của giáo án';
    END IF;
    SELECT id INTO target_id FROM edu_day_plans WHERE classroom_id=m.classroom_id AND team_plan_id=m.team_plan_id
        AND day_date=target_date;
    IF target_id IS NULL THEN
        m.id := nextval('edu_class_doc_id_seq');
        m.doc_key := left(m.doc_key,-1) || (target_date-m.week_start);
        m.day_date := target_date;
        m.content := jsonb_build_object('weekPart',m.content->'weekPart');
        m.week_last_author_id := NULL;
        INSERT INTO edu_day_plans SELECT m.*;
        target_id := m.id;
    END IF;
    IF TG_OP='INSERT' THEN
        INSERT INTO edu_resource_attachments(day_plan_id,activity_key,activity_label,item_id,sort_order,created_by,created_at)
        VALUES (target_id,NEW.activity_key,NEW.activity_label,NEW.item_id,NEW.sort_order,NEW.created_by,NEW.created_at)
        RETURNING id INTO NEW.id;
    ELSE
        UPDATE edu_resource_attachments SET day_plan_id=target_id,activity_key=NEW.activity_key,
            activity_label=NEW.activity_label,item_id=NEW.item_id,sort_order=NEW.sort_order WHERE id=OLD.id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_edu_write_week_attachment INSTEAD OF INSERT OR UPDATE OR DELETE ON edu_week_resource_attachments
    FOR EACH ROW EXECUTE FUNCTION edu_write_week_attachment();
