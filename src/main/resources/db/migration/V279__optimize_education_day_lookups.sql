-- EDU-98: one row per date in a dossier, including days without a linked week plan.
-- The unique index also supports fetching the five days of a teaching week.
ALTER TABLE edu_day_plans
    ADD CONSTRAINT uq_edu_day_dossier_date UNIQUE (day_dossier_id, day_date);

-- idx_edu_breaks_owner already indexes edu_breaks(team_plan_id).
DROP INDEX IF EXISTS idx_edu_breaks_team_plan_id_team;
