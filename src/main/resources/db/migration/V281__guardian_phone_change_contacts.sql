ALTER TABLE guardian_phone_change_requests ADD COLUMN affected_contacts jsonb;

-- Pre-V63 records may lack a citizen ID. PostgreSQL applies even a NOT VALID check
-- to updates of these rows. Permit a phone-only update on an existing legacy contact.
CREATE FUNCTION check_guardian_legacy_phone_update() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF OLD.citizen_id IS NULL AND
           (to_jsonb(NEW) - ARRAY['phone', 'updated_at']) = (to_jsonb(OLD) - ARRAY['phone', 'updated_at']) THEN
            RETURN NEW;
        END IF;
    END IF;
    RAISE check_violation USING MESSAGE = 'Guardian citizen ID is required',
        CONSTRAINT = 'ck_child_guardians_citizen_id_required';
END;
$$;

ALTER TABLE child_guardians DROP CONSTRAINT ck_child_guardians_citizen_id_required;
CREATE TRIGGER ck_child_guardians_citizen_id_required BEFORE INSERT OR UPDATE ON child_guardians
FOR EACH ROW WHEN (NEW.citizen_id IS NULL) EXECUTE FUNCTION check_guardian_legacy_phone_update();
