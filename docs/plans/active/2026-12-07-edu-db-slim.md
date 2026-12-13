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
updated: 2026-12-13
---
# Plan — Gọn DB kế hoạch giáo dục (G94-572 BE / G94-573 FE)

## Bước 3 ngày 13/12/2026 — Kiểm tra JSONB và lưu lịch sử duyệt

- Tiền duyệt bước 3. EDU-16, EDU-79, EDU-98 áp dụng cho biểu mẫu và tách ngày. EDU-102, EDU-111, EDU-112 liên quan đến bản phát hành và bỏ bản nháp.
- V280 kiểm tra kiểu các trường JSON của chủ đề, tuần, ngày, danh sách duyệt và bản in. Cho phép bản nháp thiếu trường và mục đích tuần dạng chuỗi cũ.
- Mỗi lần sửa có thay đổi hoặc xóa một dòng edu_plan_events, kể cả khi xóa hồ sơ, PostgreSQL lưu dòng cũ vào edu_plan_event_archive trong cùng giao dịch. Tra theo document_id và event_id. Không gộp kho vào lịch sử đang hiển thị. Không phục hồi dữ liệu đã xóa trước V280.
- Đã kiểm tra trên QA với 11 mẫu sai, bản nháp trống, mẫu cũ, cập nhật, xóa trực tiếp, xóa theo hồ sơ và rollback. Đạt 24 unit test và 7 Playwright trong edu-day-plan-template.spec.mjs. Trên dev local, số dòng và mã băm của cả 5 bảng giữ nguyên sau migration.
- Nếu cần hoàn tác, dùng migration tiếp theo gỡ trigger, hàm và các CHECK mới. Giữ lại kho lịch sử.

## Bổ sung ngày 13/12/2026 — Tối ưu lưu giáo án ngày

- Tiền duyệt nhóm 1, 2, 4, 5 ngày 13/12. EDU-98 (09/12) quy định mỗi ngày một dòng, API lưu theo tuần.
- AC-1: Khi lưu tuần trong EduDayPlanStore.store, đọc ID của các ngày bằng một truy vấn theo hồ sơ và khoảng thứ Hai đến thứ Sáu. Giữ nguyên ID, khóa phiên bản và quy tắc giữ ngày có học liệu.
- AC-2: Chặn trùng (day_dossier_id, day_date) kể cả khi week_plan_id trống. Dùng chỉ mục do UNIQUE tạo cho cả truy vấn tuần và EduResourceAttachmentStoringImpl.dayRow.
- AC-3: Giữ idx_edu_breaks_owner, bỏ chỉ mục trùng trên team_plan_id. Không sửa migration cũ.
- Một giai đoạn: V279, sửa repository, unit test và kiểm tra trên DB QA riêng. Đo EXPLAIN ANALYZE trước và sau trên cùng mẫu. Nếu có ngày trùng thì dừng migration, không tự xóa dữ liệu.
- Hoàn tác sau triển khai bằng migration tiếp theo bỏ ràng buộc mới và tạo lại chỉ mục cũ nếu cần. Không thay đổi API.

### Kiểm chứng 13/12/2026

- AC-1: EduDayPlanStoreTest và EduDayWeekCodecTest đạt 5/5. Playwright đạt 3/3 bước chuẩn bị (ST-003-05, ST-004-02, ST-004-03) và 7/7 ca edu-day-plan-template. Lần đầu thiếu ST-003-05 nên còn một tuần chưa đặt tên, chạy lại đúng chuỗi đã đạt.
- AC-2: QA chặn trùng ngày ngay cả khi week_plan_id trống. Trên bảng tạm 50.000 dòng (10.000 hồ sơ, mỗi hồ sơ 5 ngày), cùng truy vấn lấy 5 ngày giảm từ 417 xuống 7 lượt truy cập khối cục bộ sau khi có UNIQUE. Đây là phép đo SQL trên dữ liệu tổng hợp, chưa đo thời gian toàn bộ API.
- AC-3: Flyway V279 đã chạy trên QA và DB dev local. Kiểm tra sau migration còn idx_edu_breaks_owner, không còn chỉ mục trùng. Số dòng và mã băm dữ liệu giáo án ngày cùng các kỳ nghỉ trên DB dev giữ nguyên.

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
- 07/12/2026 Giai đoạn 1 xong: enum `EduDuration`; GET `/education-plans/duration-policy` giữ (chỉ đọc, trả `{theme, branch}` cố định), bỏ PUT, `EduDurationPolicyService`, field `durationPolicySnapshot` ở response kế hoạch năm/tổ, ApiCode 7210/7211; V253 bỏ cột (chạy thử trong giao dịch rồi rollback trên carenest_900_merged). Không clone được DB (BE đang kết nối).
  - Test integration (Testcontainers) chưa chạy: đã bỏ dòng `UPDATE edu_settings SET duration_policy` (cho chủ đề 1 tuần) ở 6 lớp test + 2 test cấu hình/bản chụp; fixture chủ đề 1 tuần trong các test đó có thể fail khi chạy → cần Tiền cho chạy rồi sửa fixture sang 2 tuần.
  - Seed dev `R__dev_04_education.sql`: bỏ cột số tuần; dòng INSERT `edu_class_docs` của seed còn lệch V233 từ trước (xử lý ở giai đoạn 3).
