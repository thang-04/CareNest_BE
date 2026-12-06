-- EDU-56 sửa 07/12/2026: số tuần chủ đề/nhánh cố định trong BE (EduDuration), bỏ cấu hình và bản chụp
ALTER TABLE edu_settings DROP COLUMN duration_policy, DROP COLUMN duration_revision;
ALTER TABLE edu_year_plans DROP COLUMN duration_policy_snapshot;
ALTER TABLE edu_team_plans DROP COLUMN duration_policy_snapshot;
ALTER TABLE edu_class_branch_calendars DROP COLUMN duration_policy_snapshot;
