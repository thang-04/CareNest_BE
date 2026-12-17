-- Giai đoạn 3 (D1): bỏ bảng edu_class_doc_releases.
-- Mỗi lần ban hành là một dòng mới trong edu_plan_documents: doc_type RELEASE, version_no, source_id = hồ sơ gốc.
-- Giữ nguyên dữ liệu.

ALTER TABLE edu_plan_documents
    ADD COLUMN version_no INTEGER NOT NULL DEFAULT 1,
    DROP CONSTRAINT edu_plan_documents_doc_type_check,
    DROP CONSTRAINT ck_edu_plan_documents_scope;
ALTER TABLE edu_plan_documents
    ADD CONSTRAINT edu_plan_documents_doc_type_check
        CHECK (doc_type IN ('SEMESTER', 'THEME', 'WEEK', 'DOSSIER', 'DAY', 'RELEASE')),
    ADD CONSTRAINT ck_edu_plan_documents_scope CHECK (
        CASE doc_type
            -- bản ban hành phải còn hồ sơ gốc (xóa gốc đã ban hành bị chặn như trước)
            WHEN 'RELEASE' THEN source_id IS NOT NULL AND completed_at IS NOT NULL AND print_snapshot IS NOT NULL
            WHEN 'SEMESTER' THEN semester_no IS NOT NULL AND theme_id IS NULL
            ELSE semester_no IS NULL AND theme_id IS NOT NULL
        END);
CREATE UNIQUE INDEX uq_edu_plan_documents_release
    ON edu_plan_documents (source_id, version_no) WHERE doc_type = 'RELEASE';

INSERT INTO edu_plan_documents (doc_type, code, status, classroom_id, team_plan_id, theme_id, semester_no, source_id,
        version_no, print_snapshot, completed_at, created_by, updated_by, created_at, updated_at)
SELECT 'RELEASE', root.code || '_v' || r.dossier_version, 'APPROVED', root.classroom_id, root.team_plan_id,
       root.theme_id, root.semester_no, root.id, r.dossier_version, r.print_snapshot, r.released_at,
       r.approved_by, r.approved_by, r.released_at, r.released_at
FROM edu_class_doc_releases r
JOIN edu_plan_documents root ON root.id = coalesce(r.semester_package_id, r.day_dossier_id)
ORDER BY r.released_at, r.id;

DO $$
BEGIN
    IF (SELECT count(*) FROM edu_class_doc_releases)
            <> (SELECT count(*) FROM edu_plan_documents WHERE doc_type = 'RELEASE') THEN
        RAISE EXCEPTION 'Chuyển thiếu bản ban hành';
    END IF;
END $$;

DROP TABLE edu_class_doc_releases;

-- View giữ hình dạng cũ cho ứng dụng.
CREATE VIEW edu_class_doc_releases AS
SELECT d.id,
       CASE WHEN root.doc_type = 'SEMESTER' THEN root.id END AS semester_package_id,
       CASE WHEN root.doc_type = 'DOSSIER' THEN root.id END AS day_dossier_id,
       d.version_no::bigint AS dossier_version,
       d.print_snapshot,
       d.created_by AS approved_by,
       d.completed_at AS released_at
FROM edu_plan_documents d
JOIN edu_plan_documents root ON root.id = d.source_id
WHERE d.doc_type = 'RELEASE';

CREATE FUNCTION edu_write_release() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'INSERT' THEN
        RAISE EXCEPTION 'Bản đã ban hành không được sửa hoặc xóa';
    END IF;
    NEW.id := nextval('edu_class_doc_id_seq');
    INSERT INTO edu_plan_documents (id, doc_type, code, status, classroom_id, team_plan_id, theme_id, semester_no,
        source_id, version_no, print_snapshot, completed_at, created_by, updated_by, created_at, updated_at)
    SELECT NEW.id, 'RELEASE', code || '_v' || NEW.dossier_version, 'APPROVED', classroom_id, team_plan_id, theme_id,
        semester_no, id, NEW.dossier_version, NEW.print_snapshot, NEW.released_at, NEW.approved_by, NEW.approved_by,
        NEW.released_at, NEW.released_at
    FROM edu_plan_documents WHERE id = coalesce(NEW.semester_package_id, NEW.day_dossier_id);
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Không tìm thấy hồ sơ được ban hành';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_edu_class_doc_releases_write INSTEAD OF INSERT OR UPDATE OR DELETE ON edu_class_doc_releases
    FOR EACH ROW EXECUTE FUNCTION edu_write_release();
