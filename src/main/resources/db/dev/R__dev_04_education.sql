-- Bộ dữ liệu dev (profile "dev"): kho học liệu cá nhân. Dữ liệu giả nhìn như thật. Chạy sau dev 01–03. Neo CURRENT_DATE.
-- Không seed kế hoạch giáo dục (năm học, tổ, hồ sơ lớp): Tiền chốt 08/12/2026 xóa để test lại theo nghiệp vụ chuẩn.
-- Chạy lại: chỉ thêm phần còn thiếu, không ghi đè dữ liệu người dùng đã sửa.

SET LOCAL client_min_messages = warning;

-- ===== Ngữ cảnh: năm học, người phụ trách (tra theo phân công còn hiệu lực) =====
DROP TABLE IF EXISTS _e_ctx, _e_ag, _e_theme_def, _e_branch_def, _e_act_def, _e_act_meta, _e_yp, _e_tick,
    _e_team, _e_tt, _e_tw, _e_tg, _e_tact, _e_cls, _e_cc, _e_wk, _e_cell, _e_root, _e_ev, _e_res_def,
    _e_crow, _e_ccont, _e_wkcal, _e_copy, _e_tstate, _e_hol, _e_doc, _e_corner;

CREATE TEMP TABLE _e_ctx AS
WITH sy AS (
    SELECT id, start_date, end_date, semester1_start, semester1_end, semester2_start, semester2_end
    FROM school_years WHERE name = '2026-2027'
), act AS (
    SELECT sa.user_id, sa.staff_role, sa.campus_id, u.full_name
    FROM staff_assignments sa JOIN user_accounts u ON u.id = sa.user_id
    WHERE u.status = 'ACTIVE' AND sa.valid_from <= CURRENT_DATE AND (sa.valid_to IS NULL OR sa.valid_to >= CURRENT_DATE)
)
SELECT sy.id AS sy_id, sy.start_date, sy.end_date, sy.semester1_start AS s1s, sy.semester1_end AS s1e,
       sy.semester2_start AS s2s, sy.semester2_end AS s2e,
       p.user_id AS hp_id, p.full_name AS hp_name,
       va.user_id AS vpa_id, va.full_name AS vpa_name, vb.user_id AS vpb_id, vb.full_name AS vpb_name,
       ca.id AS cs_a, cb.id AS cs_b,
       CURRENT_DATE AS cd,
       st.workflow_revision AS wf_rev,
       st.week_rows::jsonb AS week_rows
FROM sy
CROSS JOIN edu_settings st
JOIN campuses ca ON ca.code = 'CS-A'
JOIN campuses cb ON cb.code = 'CS-B'
JOIN LATERAL (SELECT user_id, full_name FROM act WHERE staff_role = 'PRINCIPAL' ORDER BY user_id LIMIT 1) p ON true
JOIN LATERAL (SELECT user_id, full_name FROM act WHERE staff_role = 'VICE_PRINCIPAL' AND campus_id = ca.id ORDER BY user_id LIMIT 1) va ON true
JOIN LATERAL (SELECT user_id, full_name FROM act WHERE staff_role = 'VICE_PRINCIPAL' AND campus_id = cb.id ORDER BY user_id LIMIT 1) vb ON true
WHERE st.id = 1;

-- ===== Kho học liệu cá nhân (spec 901): chỉ liên kết YouTube / Google Docs, không tệp S3, chưa gắn giáo án =====
CREATE TEMP TABLE _e_res_def (no int, title text, link text, sort int);
INSERT INTO _e_res_def VALUES
 (1, 'Bài hát "Cháu đi mẫu giáo"', 'yt', 1),
 (2, 'Bộ tranh "Trường mầm non của bé"', 'slides', 1),
 (3, 'Video "Bé tập rửa tay đúng cách"', 'yt', 2),
 (4, 'Truyện tranh "Ba cô gái"', 'slides', 3),
 (5, 'Bài hát "Cả nhà thương nhau"', 'yt', 3),
 (6, 'Bài giảng "Một số nghề quen thuộc"', 'slides', 4),
 (7, 'Video "Ngày Nhà giáo Việt Nam 20/11"', 'yt', 4),
 (8, 'Bộ tranh "Con vật nuôi trong gia đình"', 'slides', 5),
 (9, 'Bài hát "Đố bạn"', 'yt', 5),
 (10, 'Video "Hạt đậu nảy mầm"', 'yt', 6),
 (11, 'Truyện "Sự tích quả dưa hấu"', 'doc', 6),
 (12, 'Bài hát "Sắp đến Tết rồi"', 'yt', 7);

-- Mỗi GV đang được phân lớp (cả GV chủ nhiệm và GV cùng lớp) có 5 học liệu chọn theo hash
INSERT INTO edu_resource_items (kind, title, owner_id, age_group_id, upload_request_id, url, created_at, updated_at)
SELECT 'LINK', x.title, x.user_id, x.ag_id, md5('res:' || x.user_id || ':' || x.no)::uuid,
       CASE x.link WHEN 'yt' THEN 'https://www.youtube.com/watch?v=' || substr(md5('yt:' || x.no), 1, 11)
                   WHEN 'slides' THEN 'https://docs.google.com/presentation/d/' || md5('sl:' || x.user_id || ':' || x.no) || '/edit'
                   ELSE 'https://docs.google.com/document/d/' || md5('dc:' || x.user_id || ':' || x.no) || '/edit' END,
       x.at, x.at
FROM (
    SELECT t.user_id, t.ag_id, r.no, r.title, r.link,
           ((LEAST(c.cd - 1, date '2026-09-05' + abs(hashtext(t.user_id || ':' || r.no)) % 60)) + time '20:15')
               AT TIME ZONE 'Asia/Ho_Chi_Minh' AS at,
           row_number() OVER (PARTITION BY t.user_id ORDER BY abs(hashtext('pick:' || t.user_id || ':' || r.no))) AS rk
    FROM (SELECT DISTINCT ON (sa.user_id) sa.user_id, cr.age_group_id AS ag_id
          FROM staff_assignments sa JOIN user_accounts u ON u.id = sa.user_id JOIN classrooms cr ON cr.id = sa.classroom_id
          CROSS JOIN _e_ctx c
          WHERE sa.staff_role = 'TEACHER' AND u.status = 'ACTIVE' AND cr.school_year_id = c.sy_id
            AND sa.valid_from <= c.cd AND (sa.valid_to IS NULL OR sa.valid_to >= c.cd)
          ORDER BY sa.user_id, sa.is_homeroom DESC) t
    CROSS JOIN _e_res_def r CROSS JOIN _e_ctx c
) x
WHERE x.rk <= 5
ON CONFLICT (owner_id, upload_request_id) DO NOTHING;

DROP TABLE IF EXISTS _e_ctx, _e_ag, _e_theme_def, _e_branch_def, _e_act_def, _e_act_meta, _e_yp, _e_tick,
    _e_team, _e_tt, _e_tw, _e_tg, _e_tact, _e_cls, _e_cc, _e_wk, _e_cell, _e_root, _e_ev, _e_res_def,
    _e_crow, _e_ccont, _e_wkcal, _e_copy, _e_tstate, _e_hol, _e_doc, _e_corner;
