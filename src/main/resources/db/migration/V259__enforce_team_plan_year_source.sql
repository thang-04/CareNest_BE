-- EDU-91: only a published year plan can supply a team plan.
ALTER TABLE edu_year_plans
    ADD COLUMN published_source_id bigint
        GENERATED ALWAYS AS (CASE WHEN status = 'APPROVED' THEN id END) STORED,
    ADD CONSTRAINT uq_edu_year_plan_published_source
        UNIQUE (published_source_id, school_year_id, age_group_id);

-- A legacy team without a source still has a NULL curriculum_source_plan_id.
-- Check at commit so issuing a year and syncing its team works in either flush order.
ALTER TABLE edu_team_plans
    DROP CONSTRAINT fk_edu_team_plans_curriculum_source,
    ADD CONSTRAINT fk_edu_team_plans_curriculum_source
        FOREIGN KEY (curriculum_source_plan_id, school_year_id, age_group_id)
        REFERENCES edu_year_plans (published_source_id, school_year_id, age_group_id)
        DEFERRABLE INITIALLY DEFERRED;
