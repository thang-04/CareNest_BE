-- age_groups.regulation_ref không được đọc hay ghi ở BE, FE, app. Nhóm tuổi chuẩn vẫn bắt buộc có sĩ số tối đa.
ALTER TABLE age_groups DROP CONSTRAINT ck_age_groups_standard_reference;
ALTER TABLE age_groups
    ADD CONSTRAINT ck_age_groups_standard_reference
        CHECK (NOT standard_group OR max_class_size IS NOT NULL);
ALTER TABLE age_groups DROP COLUMN regulation_ref;
