-- V263 xóa nhánh của lớp; lớp đã có gói học kỳ không được EduClassRootSeeder chép lại.
-- Chép một lần nhánh của kế hoạch tổ cho các lớp đó (BE:EDU-14). Chỉ lớp chưa có nhánh nào.
INSERT INTO edu_branches (theme_id, source_branch_id, name, start_date, end_date, sort_order, team_plan_id,
                          classroom_id, branch_key, updated_by, lock_version)
SELECT t.theme_id, t.id, t.name, t.start_date, t.end_date, t.sort_order, t.team_plan_id,
       k.classroom_id, gen_random_uuid(), k.created_by, 1
FROM (SELECT DISTINCT ON (classroom_id, team_plan_id) classroom_id, team_plan_id, created_by
      FROM edu_plan_documents
      WHERE doc_type = 'SEMESTER'
      ORDER BY classroom_id, team_plan_id, id) k
JOIN edu_branches t ON t.team_plan_id = k.team_plan_id AND t.classroom_id IS NULL
                   AND t.start_date IS NOT NULL AND t.end_date IS NOT NULL
WHERE NOT EXISTS (SELECT 1 FROM edu_branches b
                  WHERE b.classroom_id = k.classroom_id AND b.team_plan_id = k.team_plan_id);
