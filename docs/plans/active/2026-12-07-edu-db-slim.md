---
title: Gọn DB kế hoạch giáo dục — gộp bảng, bỏ JSONB ở KH chủ đề/năm/tổ, số tuần cố định
status: in-progress
owner: Tiền
jira: G94-572 / BE-FEAT-185 · FE: G94-573 / FE-FEAT-185
branch: feature/G94-572-BE-FEAT-185-split-class-docs
modules: [education-plan, observation]
rules: [EDU-56, EDU-66, EDU-68, EDU-71, EDU-78, EDU-121, EDU-54, EDU-55, EDU-91]
risk: high
created: 2026-12-07
updated: 2026-12-07
---
# Plan — Gọn DB kế hoạch giáo dục (G94-572 BE / G94-573 FE)

Trạng thái: **Tiền duyệt 07/12/2026** (bản vẽ `docs_DCMDUNGQUEN/ke_hoach_giao_duc_db_gop.drawio` tab 10, 11). Làn L.

## Quyết định (Tiền 07/12/2026)

- Ít bảng nhất: thêm cột thay vì bảng; n–n dùng bảng trung gian; bảng chỉ chứa khóa thì gộp.
- Bản chụp (lịch sử, bản ban hành, bản in) giữ JSON. Nội dung tuần, ngày, chủ đề nhánh giữ JSON (chưa đổi lần này).
- Dữ liệu cũ được phép mất (chưa lên prod); migration vẫn chuyển dữ liệu khi rẻ.
- EDU-56 sửa: số tuần cố định trong BE (`EduDuration`: chủ đề 2–4, nhánh 1–2 tuần học); bỏ cấu hình + bản chụp; bỏ EDU-68, EDU-71.
- API giữ nguyên hình dạng JSON (FE chỉ gỡ phần cấu hình số tuần).

## Giai đoạn 1 — Số tuần cố định (V234)

- BE: enum `utils/enums/EduDuration` (THEME 2–4, BRANCH 1–2). Mọi chỗ đọc `durationPolicy`/`durationPolicySnapshot` dùng enum.
- Migration: bỏ `edu_settings.duration_policy`, `duration_revision`; bỏ `duration_policy_snapshot` ở `edu_year_plans`, `edu_team_plans`, `edu_class_branch_calendars`.
- API: bỏ endpoint/field cấu hình số tuần (ghi trong Progress log, đổi contract đã được duyệt).
- FE: gỡ phần cấu hình số tuần ở trang Cấu hình kế hoạch giáo dục; giới hạn hiển thị lấy từ hằng/khi BE trả.

## Giai đoạn 2 — Gộp KH năm học + tổ (V235)

- `edu_plans` (JPA SINGLE_TABLE, cột phân loại `level` YEAR/TEAM): `EduYearPlan`, `EduTeamPlan` giữ class, đổi bảng. Id giữ nguyên (chung `edu_plan_id_seq`).
- 8 bảng con (`edu_breaks`, `edu_themes`, `edu_plan_branch_templates`, `edu_plan_sub_domains`, `edu_plan_expected_results`, `edu_plan_goals`, `edu_plan_events`, `edu_document_authors`): `school_year_plan_id` + `team_plan_id` → `plan_id` FK `edu_plans`.
- `approvals` JSON → bảng `edu_plan_approvals` (plan_id, user_id, approver_name, role_key, round, note, approved_at).
- `completion_policy` JSON → `creator_roles`, `reviewer_roles` VARCHAR[].
- `edu_plan_defaults` → cột `config_reset`, `day_template` (JSONB) ở `edu_settings`.
- Sửa SQL gốc ở `ThemeEvaluationRepository`, `EduSettingsRepository`, `EduDomainBootstrap`.

## Giai đoạn 3 — Tài liệu lớp: gộp 6 bảng con, KH chủ đề bỏ JSON (V236)

- `edu_class_docs` thêm `theme_id`, `week_start`, `semester_no`, `env_in`, `env_out`; bỏ 6 bảng con; UNIQUE index có điều kiện theo loại.
- 5 bảng KH chủ đề: `edu_class_theme_goals`, `edu_class_theme_ticks`, `edu_class_theme_activities`, `edu_class_theme_activity_goals`, `edu_class_theme_activity_lines`.
- BE: lớp chuyển `content` JSON ↔ bảng ở tầng lưu/đọc KH chủ đề (API không đổi).

## Kiểm chứng

- Unit test liên quan từng phần (`mvnw test -Dtest=...`), `node --test` FE liên quan.
- Migration chạy thử trên bản sao DB (`createdb -T carenest_900_merged`) trong container, không đụng DB đang dùng.
- Integration test (Testcontainers), e2e: chỉ khi Tiền yêu cầu — báo rõ test nào cần chạy lại.

## Progress log

- 07/12/2026: viết plan.
- 07/12/2026 Giai đoạn 1 xong: enum `EduDuration`; GET `/education-plans/duration-policy` giữ (chỉ đọc, trả `{theme, branch}` cố định), bỏ PUT, `EduDurationPolicyService`, field `durationPolicySnapshot` ở response kế hoạch năm/tổ, ApiCode 7210/7211; V234 bỏ cột (chạy thử trong giao dịch rồi rollback trên carenest_900_merged). Không clone được DB (BE đang kết nối).
  - Test integration (Testcontainers) chưa chạy: đã bỏ dòng `UPDATE edu_settings SET duration_policy` (cho chủ đề 1 tuần) ở 6 lớp test + 2 test cấu hình/bản chụp; fixture chủ đề 1 tuần trong các test đó có thể fail khi chạy → cần Tiền cho chạy rồi sửa fixture sang 2 tuần.
  - Seed dev `R__dev_04_education.sql`: bỏ cột số tuần; dòng INSERT `edu_class_docs` của seed còn lệch V233 từ trước (xử lý ở giai đoạn 3).
- 07/12/2026 Giai đoạn 2 xong (V235): `edu_plans` SINGLE_TABLE cột `plan_level` (SCHOOL_YEAR/TEAM — đặt tên theo enum `EduPlanLevel` sẵn có thay vì YEAR/TEAM); 8 bảng con `plan_id`; `edu_plan_approvals` khóa (plan_id, sort_order) (giữ thứ tự lượt duyệt, không cần cột id); `creator_roles`/`reviewer_roles`; `edu_plan_defaults` → cột `edu_settings`. Entity giữ API JSON cho service (adapter `getApprovals`/`getCompletionPolicy`), nên service/DTO/API không đổi.
  - Kiểm: V235 + seed dev 04/05/06 chạy thử trong giao dịch trên bản sao `carenest_slim_try` (pg_dump): phần kế hoạch qua; seed lỗi ở INSERT `edu_class_docs` (lệch V233 từ trước, giai đoạn 3 sửa). Unit test liên quan đạt (EduTeamAutoDraft, EduYearPlanEditing, EduWorkflowPublication, YearPlanPublicationValidator, EduPlanApprovalColumnsTest mới).
  - SQL trong ~16 integration test đã đổi sang `edu_plans`/`plan_id`/`plan_level`; chưa chạy (Testcontainers). Migration test ghim Flyway cũ giữ tên bảng cũ.
- 07/12/2026 Giai đoạn 3 (chưa code, dừng vì hết lượt dùng) — ghi chú thiết kế để làm tiếp:
  - Java chỉ có 1 commit tách cây (49b0deee): đưa `EduClassDoc` về class thường (bỏ JOINED + 6 lớp con), thêm lại cột `theme_id`, `week_start`, `semester_no` + `env_in`, `env_out`; `EduClassDocRepository` trả JPQL về `d.themeId`/`d.semesterNo` như trước 49b0deee.
  - Nội dung KH chủ đề (`rows{goalId:{contents}}`, `envIn/envOut`, `activities[{id,slot,name,goalIds,contentRefs "goal:line",origin,legacy}]`, `customTicks{contentId:bool}`) chuyển trong `getContent()/changeContent()` của entity (adapter như approvals) ⇒ service/API không đổi. Bảng dùng @ElementCollection, FK giữa bảng thẻ ↔ bảng trung gian DEFERRABLE.
  - Đề xuất lệch bản vẽ (ghi khi bàn giao): `goal_id`/`content_id` không đặt FK vì EDU-26 cần giữ tham chiếu MT đã rời để báo ô đỏ; khóa thẻ (doc_id, id) vì bản chép phiên bản mới giữ cùng mã "c-uuid"; thêm cột `legacy` cho thẻ cũ.
  - Seed dev 04: INSERT `edu_class_docs` dùng lại các cột theme_id/week_start/semester_no ⇒ chạy được sau V236.
- 07/12/2026: Tiền chốt giữ V235 (gộp KH năm học + tổ) sau khi đọc drawio tab 13. Giai đoạn 3 dừng chờ duyệt bản vẽ tab 14 (học kỳ, chủ đề nhánh, KH chủ đề, tuần, ngày lưu bằng bảng, bỏ JSON nội dung; duyệt tài liệu lớp sang bảng). Code V236 đang dở trong working tree, chưa commit.
