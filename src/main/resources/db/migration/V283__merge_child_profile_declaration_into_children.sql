-- Thiết kế 16 bảng (Giáp, 12/12/2026): hồ sơ hành chính và khai báo sức khỏe 1–1 với trẻ chuyển thành cột của children.
-- Trẻ chưa có hồ sơ/khai báo thì cả nhóm cột để trống; đã có thì đủ cột bắt buộc như bảng cũ (CHD-05, CHD-06).
ALTER TABLE children
    ADD COLUMN id_number            VARCHAR(20),
    ADD COLUMN premature            VARCHAR(3),
    ADD COLUMN gestation_weeks      SMALLINT,
    ADD COLUMN ethnicity            VARCHAR(100),
    ADD COLUMN beneficiary          VARCHAR(100),
    ADD COLUMN payment_source       VARCHAR(20),
    ADD COLUMN blood_type           VARCHAR(100),
    ADD COLUMN address_province     VARCHAR(100),
    ADD COLUMN address_ward         VARCHAR(100),
    ADD COLUMN address_street       VARCHAR(300),
    ADD COLUMN allergies_state      VARCHAR(20),
    ADD COLUMN diet_state           VARCHAR(20),
    ADD COLUMN diet_text            VARCHAR(500),
    ADD COLUMN other_notes_state    VARCHAR(20),
    ADD COLUMN other_notes_text     VARCHAR(500),
    ADD COLUMN self_history_state   VARCHAR(20),
    ADD COLUMN self_history_text    VARCHAR(300),
    ADD COLUMN family_history_state VARCHAR(20),
    ADD COLUMN family_history_text  VARCHAR(300),
    ADD COLUMN tb_contact_state     VARCHAR(20),
    ADD COLUMN tb_contact_date      DATE,
    ADD COLUMN health_declared_by   BIGINT,
    ADD COLUMN health_declared_at   TIMESTAMPTZ;

UPDATE children c
SET id_number        = p.id_number,
    premature        = p.premature,
    gestation_weeks  = p.gestation_weeks,
    ethnicity        = p.ethnicity,
    beneficiary      = p.beneficiary,
    payment_source   = p.payment_source,
    blood_type       = p.blood_type,
    address_province = p.address_province,
    address_ward     = p.address_ward,
    address_street   = p.address_street
FROM child_profiles p
WHERE p.child_id = c.id;

UPDATE children c
SET allergies_state      = d.allergies_state,
    diet_state           = d.diet_state,
    diet_text            = d.diet_text,
    other_notes_state    = d.other_notes_state,
    other_notes_text     = d.other_notes_text,
    self_history_state   = d.self_history_state,
    self_history_text    = d.self_history_text,
    family_history_state = d.family_history_state,
    family_history_text  = d.family_history_text,
    tb_contact_state     = d.tb_contact_state,
    tb_contact_date      = d.tb_contact_date,
    health_declared_by   = d.declared_by,
    health_declared_at   = d.declared_at
FROM child_health_declarations d
WHERE d.child_id = c.id;

ALTER TABLE children
    ADD CONSTRAINT fk_children_health_declared_by FOREIGN KEY (health_declared_by) REFERENCES user_accounts (id),
    -- Hồ sơ hành chính: premature là cờ "đã có hồ sơ"
    ADD CONSTRAINT ck_children_profile_complete CHECK (
        premature IS NULL
        OR (ethnicity IS NOT NULL AND beneficiary IS NOT NULL AND payment_source IS NOT NULL
            AND address_province IS NOT NULL AND address_ward IS NOT NULL AND address_street IS NOT NULL)),
    ADD CONSTRAINT ck_children_premature CHECK (premature IN ('YES', 'NO')),
    ADD CONSTRAINT ck_children_gestation_weeks CHECK (gestation_weeks BETWEEN 20 AND 42),
    ADD CONSTRAINT ck_children_gestation_required CHECK (premature IS DISTINCT FROM 'YES' OR gestation_weeks IS NOT NULL),
    ADD CONSTRAINT ck_children_payment_source CHECK (payment_source = 'BHYT'),
    -- Khai báo sức khỏe: allergies_state là cờ "đã khai báo"
    ADD CONSTRAINT ck_children_declaration_complete CHECK (
        allergies_state IS NULL
        OR (diet_state IS NOT NULL AND other_notes_state IS NOT NULL AND self_history_state IS NOT NULL
            AND family_history_state IS NOT NULL AND tb_contact_state IS NOT NULL
            AND health_declared_by IS NOT NULL AND health_declared_at IS NOT NULL)),
    ADD CONSTRAINT ck_children_allergies_state CHECK (allergies_state IN ('REPORTED', 'NONE_REPORTED', 'NOT_PROVIDED')),
    ADD CONSTRAINT ck_children_diet_state CHECK (diet_state IN ('REPORTED', 'NONE_REPORTED', 'NOT_PROVIDED')),
    ADD CONSTRAINT ck_children_other_notes_state CHECK (other_notes_state IN ('REPORTED', 'NONE_REPORTED', 'NOT_PROVIDED')),
    ADD CONSTRAINT ck_children_self_history_state CHECK (self_history_state IN ('REPORTED', 'NONE_REPORTED')),
    ADD CONSTRAINT ck_children_family_history_state CHECK (family_history_state IN ('REPORTED', 'NONE_REPORTED')),
    ADD CONSTRAINT ck_children_tb_contact_state CHECK (tb_contact_state IN ('REPORTED', 'NONE_REPORTED')),
    ADD CONSTRAINT ck_children_diet_text CHECK ((diet_state = 'REPORTED') IS NOT DISTINCT FROM (diet_text IS NOT NULL)
        OR diet_state IS NULL AND diet_text IS NULL),
    ADD CONSTRAINT ck_children_other_notes_text CHECK (
        (other_notes_state = 'REPORTED') IS NOT DISTINCT FROM (other_notes_text IS NOT NULL)
        OR other_notes_state IS NULL AND other_notes_text IS NULL),
    ADD CONSTRAINT ck_children_self_history_text CHECK (
        (self_history_state = 'REPORTED') IS NOT DISTINCT FROM (self_history_text IS NOT NULL)
        OR self_history_state IS NULL AND self_history_text IS NULL),
    ADD CONSTRAINT ck_children_family_history_text CHECK (
        (family_history_state = 'REPORTED') IS NOT DISTINCT FROM (family_history_text IS NOT NULL)
        OR family_history_state IS NULL AND family_history_text IS NULL),
    ADD CONSTRAINT ck_children_tb_contact_date CHECK (
        (tb_contact_state = 'REPORTED') IS NOT DISTINCT FROM (tb_contact_date IS NOT NULL)
        OR tb_contact_state IS NULL AND tb_contact_date IS NULL);

-- Dị ứng trước đây trỏ khai báo; nay trỏ thẳng trẻ (khai báo nằm trên cùng dòng children).
ALTER TABLE child_allergies DROP CONSTRAINT fk_child_allergies_child_id;
ALTER TABLE child_allergies
    ADD CONSTRAINT fk_child_allergies_child_id FOREIGN KEY (child_id) REFERENCES children (id);

DROP TABLE child_profiles;
DROP TABLE child_health_declarations;
