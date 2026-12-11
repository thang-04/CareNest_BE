-- EDU-111 (9) (Tiền 10/12/2026): ghi chú theo chủ đề nhánh thay vì theo tuần.
ALTER TABLE edu_branches ADD COLUMN note TEXT;

-- Gộp ghi chú tuần cũ của nhánh theo thứ tự tuần, bỏ dòng trùng chữ liền nhau của cùng nhánh.
UPDATE edu_branches b
SET note = n.note
FROM (SELECT branch_id, string_agg(note, E'\n' ORDER BY first_week) AS note
      FROM (SELECT branch_id, note, min(week_offset) AS first_week
            FROM edu_branch_week_notes
            GROUP BY branch_id, note) d
      GROUP BY branch_id) n
WHERE n.branch_id = b.id;

DROP TABLE edu_branch_week_notes;
