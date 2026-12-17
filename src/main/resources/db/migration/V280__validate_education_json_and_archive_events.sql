-- EDU-16/79/98. Missing keys (SQL NULL) and explicit JSON null are valid in drafts.
-- Older weekly plans may have a single free-text aim.
SET LOCAL lock_timeout = '5s';

ALTER TABLE edu_plan_documents ADD CONSTRAINT ck_edu_documents_json_shape CHECK (
    NOT jsonb_path_exists(approvals, '$[*] ? (@.type() != "object")') AND
    (print_snapshot IS NULL OR jsonb_typeof(print_snapshot) = 'object')
);

ALTER TABLE edu_theme_plans ADD CONSTRAINT ck_edu_theme_plans_json_shape CHECK (
    jsonb_typeof(content->'activities') IN ('array', 'null') AND
    jsonb_typeof(content->'rows') IN ('object', 'null')
);

ALTER TABLE edu_week_plans ADD CONSTRAINT ck_edu_week_plans_json_shape CHECK (
    jsonb_typeof(content->'aims') IN ('object', 'string', 'null') AND
    jsonb_typeof(content->'picks') IN ('object', 'null')
);

ALTER TABLE edu_day_plans ADD CONSTRAINT ck_edu_day_plans_json_shape CHECK (
    jsonb_typeof(content->'day') IN ('object', 'null') AND
    jsonb_typeof(content#>'{day,sections}') IN ('object', 'null') AND
    jsonb_typeof(content#>'{day,review}') IN ('object', 'null') AND
    jsonb_typeof(content->'goals') IN ('array', 'null') AND
    jsonb_typeof(content->'weekShape') IN ('object', 'null')
);

-- EDU-102/111/112. Keep the previous event even on a draft history rewrite
-- or a cascading document delete. Historical IDs deliberately have no live FKs.
CREATE TABLE edu_plan_event_archive (
    archive_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    archived_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    archive_operation text NOT NULL CHECK (archive_operation IN ('DELETE', 'UPDATE')),
    event_id bigint NOT NULL,
    document_id bigint NOT NULL,
    review_round integer,
    action text NOT NULL,
    actor_id bigint,
    actor_name text NOT NULL,
    actor_role text,
    note text,
    occurred_at timestamptz NOT NULL,
    deadline date
);
CREATE INDEX idx_edu_event_archive_document ON edu_plan_event_archive (document_id, event_id, archive_id);
REVOKE ALL ON edu_plan_event_archive FROM PUBLIC;

CREATE FUNCTION archive_edu_plan_event() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, public AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND OLD IS NOT DISTINCT FROM NEW THEN
        RETURN NULL;
    END IF;
    INSERT INTO edu_plan_event_archive (
        archive_operation, event_id, document_id, review_round, action, actor_id,
        actor_name, actor_role, note, occurred_at, deadline
    ) VALUES (
        TG_OP, OLD.id, OLD.document_id, OLD.review_round, OLD.action, OLD.actor_id,
        OLD.actor_name, OLD.actor_role, OLD.note, OLD.occurred_at, OLD.deadline
    );
    RETURN NULL;
END;
$$;

CREATE TRIGGER trg_archive_edu_plan_event
AFTER UPDATE OR DELETE ON edu_plan_events
FOR EACH ROW EXECUTE FUNCTION archive_edu_plan_event();
