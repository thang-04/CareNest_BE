---
title: Tách edu_class_docs thành cây cha–con
status: in-progress
owner: Tiền
jira: G94-572 / BE-FEAT-185 · FE: G94-573 / FE-FEAT-185 (không cần sửa)
branch: feature/G94-572-BE-FEAT-185-split-class-docs
modules: [education-plan]
rules: [EDU-74, EDU-75, EDU-76, EDU-79, EDU-98, EDU-102, EDU-109, EDU-110, EDU-111]
risk: high
created: 2026-12-05
updated: 2026-12-05
---
# Plan — Tách `edu_class_docs` thành cây cha–con (G94-572 BE / G94-573 FE, BE-FEAT-185)

Trạng thái: **ĐÃ LÀM** (Tiền duyệt 05/12/2026, cho chạy integration test eduplan). Làn L.

## Mục tiêu và ràng buộc (Tiền chốt 05/12/2026)

- Dữ liệu tài liệu lớp theo kiểu cha–con như V35 (lĩnh vực con → kết quả mong đợi → mục tiêu).
- **Nghiệp vụ và API giữ 100% như hiện tại**; không đổi rule EDU nào, FE không phải sửa.
- Ghi tác giả theo từng tài liệu (cách A: bảng định danh chung). Giáo án ngày **không** nối khóa với kế hoạch tuần (ghép theo `week_start` như cũ).
- Tối ưu tốc độ khi có thể.

## Dữ liệu thật (carenest_900_merged, đọc 05/12/2026)

96 dòng, 616 kB: semester 12, theme 6, week 17, dossier 53, day 5, branch 3. Tiền tố `doc_key` khớp 100% với `kind`;
mọi theme/week/dossier/day có cha; trạng thái thành viên khớp gốc; `school_year_plan_id` 0 dòng; không trigger/view;
`content` không chứa ID tài liệu khác. FK vào bảng: `edu_class_doc_releases` (semester), `edu_document_authors`
(theme/week/day/branch), `daily_activity_results`, `edu_resource_attachments` (0 dòng), `source_doc_id` (0 dòng).

## Ba phát hiện làm đổi thiết kế so với lúc bàn

1. **Thành viên cũng dùng cột duyệt.** theme/week đang có `approvals`, `history`, `sign_chain`, `print_snapshot`,
   `completed_at`… (16/17 tuần, 4/6 chủ đề); mọi loại đều có `content`. Code đọc/ghi các cột này trên mọi loại
   (vd. khôi phục bản ban hành ghi `updateWorkflowState` cho từng thành viên). ⇒ Các cột chung này **ở lại bảng định danh**;
   bảng con chỉ chứa khóa riêng của loại. Chép ~20 cột sang 6 bảng sẽ không gọn hơn mà dễ lệch.
2. **Gói học kỳ không phải lúc nào cũng có.** `ensureRoots` chỉ tạo `semester` khi năm học đã cấu hình học kỳ (EDU-74:
   "năm chưa cấu hình học kỳ ⇒ gói không có hạn"), còn kế hoạch chủ đề/hồ sơ ngày vẫn tạo được. ⇒ Kế hoạch chủ đề và hồ sơ
   ngày **không** thể bắt buộc là con của gói học kỳ; chúng là con của (lớp, kế hoạch tổ, chủ đề). Chủ đề thuộc kỳ nào vẫn
   tính theo ngày bắt đầu chủ đề như hiện nay (EDU-76 mã 2044 vẫn chặn chủ đề đổi kỳ sau khi gửi/ban hành).
3. **Tách bảng không tự làm nhanh hơn.** Bảng chỉ 616 kB; đọc theo cây phải JOIN thêm bảng con. Phần tăng tốc thật đến từ
   index và truy vấn đúng bảng (mục Tối ưu).

## Thiết kế DB — migration V233 (một file, một transaction)

```
edu_team_plans ─┬─ edu_class_docs  (bảng định danh + cột chung; giữ tên, giữ ID ⇒ 4 FK ngoài không đổi)
edu_themes ─────┤    ├─ edu_class_semester_plans   (sp_)  khóa: lớp, KH tổ, semester_no
                │    ├─ edu_class_branch_calendars (bp_)  khóa: lớp, KH tổ        + duration_policy_snapshot
                │    ├─ edu_class_theme_plans      (tp_)  khóa: lớp, KH tổ, chủ đề
                │    │    └─ edu_class_week_plans  (wp_)  khóa: theme_plan_id, week_start (thứ Hai)
                │    └─ edu_class_day_dossiers     (ds_)  khóa: lớp, KH tổ, chủ đề
                │         └─ edu_class_day_plans   (dd_)  khóa: dossier_id, week_start (thứ Hai)
```

- `edu_class_docs` giữ: `id, kind, doc_key, classroom_id, team_plan_id, status, content, approvals, history, sign_chain,
  review_round, applied_policy_revision, completion_policy, print_snapshot, completion_mode, completed_at,
  author_tracking_since, author_coverage, source_doc_id, created_by, updated_by, created_at, updated_at, version`.
  Bỏ: `school_year_plan_id` (+ `uq_edu_class_docs_natural_sy`), `theme_id`, `week_start`, `semester_no`,
  `duration_policy_snapshot` (chuyển xuống con), `ck_edu_class_docs_shape`, `uq_edu_class_docs_natural_team`.
  Thêm `UNIQUE (id, kind, classroom_id, team_plan_id)` làm đích FK ghép.
- Mỗi bảng con: `id` = PK và FK ghép `(id, kind, classroom_id, team_plan_id)` → `edu_class_docs` `ON DELETE CASCADE`
  (kiểu V35); cột `kind` cố định bằng CHECK ⇒ dòng định danh và dòng con không thể lệch loại/lớp/kế hoạch.
  Con của con (`week_plans.theme_plan_id`, `day_plans.dossier_id`) FK `DEFERRABLE INITIALLY DEFERRED` để Hibernate lưu
  cùng lần flush không vướng thứ tự. Unique tự nhiên ở bảng con thay index `COALESCE` cũ.
- Chuyển dữ liệu: INSERT từ bảng cũ giữ ID; trước đó `RAISE EXCEPTION` nếu có dòng không đặt được vào cây
  (tuần thiếu kế hoạch chủ đề, ngày thiếu hồ sơ, sai tiền tố). Sequence `edu_class_docs_id_seq` giữ nguyên.
- Kiểm dữ liệu trong migration: dựng lại "bảng cũ" bằng JOIN và so `EXCEPT` với bản chụp tạm trước khi DROP cột
  ⇒ khác 0 dòng thì dừng migration.

## Code BE

- Entity: JPA `@Inheritance(JOINED)` + `@DiscriminatorColumn(kind)`. `EduClassDoc` giữ nguyên mọi getter/setter/factory
  đang dùng (`getThemeId`, `getWeekStart`, `getSemesterNo`, `getDurationPolicySnapshot` đọc từ lớp con, loại khác trả
  `null` như hiện nay) ⇒ 4117 dòng service gần như không đổi.
- Repository: truy vấn có lọc `themeId`/`semesterNo` (`SUMMARY_WHERE`, `findAllByDossierForUpdateOrderByIdAsc`) viết
  lại bằng `treat(...)`/subquery, cùng kết quả. Khóa dòng (`FOR UPDATE`) giữ trên bảng định danh như cũ.
- Các chỗ xóa (`deleteDraftWeekDocs`, khôi phục bản ban hành) xóa lá (week/day) — kiểm lại không xóa cha còn con.
- FE: API không đổi ⇒ dự kiến không sửa; nhánh G94-573 chỉ dùng nếu phát hiện chỗ cần.

## Tối ưu tốc độ (đo bằng `EXPLAIN ANALYZE` trước/sau, báo số thật)

- Index bảng định danh: `(classroom_id, team_plan_id)` (truy vấn dùng 16 chỗ), `(status)` cho hàng chờ duyệt/job nhắc hạn.
- Truy vấn chỉ cần một loại ⇒ đọc thẳng bảng con, không JOIN cả 6 bảng.
- Không đổi hành vi đọc ở service (vd. gom các lần đọc lặp `findAllByClassroomIdAndYearPlanId` trong một request) —
  ghi thành đề xuất riêng nếu đo thấy chậm.

## Rule đã đối chiếu

EDU-74/75/76 (gói/hồ sơ, khóa thời gian, mã 2044), EDU-79 (tuần sửa trong hồ sơ ngày), EDU-98 (tạo sẵn gốc khi ban
hành tổ), EDU-102 (bản ban hành bất biến, `print_snapshot.members` dùng `docKey`), EDU-109/110/111 (hạn, chuỗi duyệt,
khóa nhánh). Không đổi rule nào; không cần ghi bản chuẩn.

## Kiểm chứng (cần Tiền cho phép phần ngoài unit test)

1. Chạy V233 trên bản sao `carenest_900_merged` (DB mới, không đụng DB đang dùng), so số dòng + EXCEPT.
2. Unit test liên quan (`EduClassDoc*`, `EduWorkflow*`, `EduLessonQuery*`, `LearningResource*`, `ResourceLibrary*`).
3. **Xin phép:** integration test Testcontainers nhóm eduplan (25 file chạm bảng này) — đây là cách duy nhất chứng minh
   "giống 100%"; và e2e edu nếu Tiền muốn.

## Tài liệu cập nhật cùng lượt

`docs/database/DATA_DICTIONARY.md`, `docs/modules/education-plan.md` (bảng, pitfalls), plan này (Progress log).

## Rollback

Trước khi chạy trên DB dùng chung: `pg_dump` bảng `edu_class_docs` + 4 bảng FK. Migration ngược viết sẵn (gộp lại 1 bảng
từ JOIN) nhưng chỉ dùng khi Tiền yêu cầu.

## Progress log

- 05/12/2026: khảo sát dữ liệu + code, viết plan. Chưa sửa code/DB.
- 05/12/2026: Tiền duyệt plan + cho chạy integration test eduplan. Làm: V233, entity JOINED (6 lớp con), 2 truy vấn JPQL
  viết lại bằng subquery bảng con, fixture test thêm dòng con (`support/EduClassDocRows`), DATA_DICTIONARY/ERD/module card.
- Lần chạy 1: 590 test, 4 lỗi — (a) xóa kế hoạch tổ: FK `theme_id` bảng con kiểm trước khi CASCADE hai tầng xóa xong ⇒
  đổi sang `DEFERRABLE INITIALLY DEFERRED`; (b) đổi `team_plan_id` ở bảng định danh bị FK ghép chặn ⇒ thêm
  `ON UPDATE CASCADE` (giữ hành vi cũ); (c) test chạy lại đoạn V128 đọc `d.theme_id` ⇒ test dựng dạng cũ từ cây.
  Hệ quả (a): xóa riêng một chủ đề đang có tài liệu lớp vẫn bị chặn nhưng lỗi nổ lúc commit thay vì lúc flush
  (luồng app không xóa chủ đề đã có tài liệu lớp — chủ đề của kế hoạch tổ đã ban hành chỉ đổi qua phiên bản mới).
- Lần chạy 2: 590 test (eduplan unit + integration, controller/repository eduplan, 4 test observation + SchoolYearService có
  fixture sửa) — 0 lỗi.
- Migration thử trên bản sao `carenest_900_merged` (DB `carenest_v233_test`): 96 dòng → 12/3/6/17/53/5, so EXCEPT 0 dòng;
  xóa kế hoạch tổ có kế hoạch chủ đề + tuần vẫn chạy.
- Đo `EXPLAIN ANALYZE` (96 dòng): tài liệu theo lớp + kế hoạch tổ 0,07–0,17 ms → 0,61–0,81 ms (JOIN 6 bảng con);
  hàng chờ theo trạng thái 0,07–0,10 ms → 0,03–0,07 ms (index mới). Cả hai dưới 1 ms, không phải điểm nghẽn.
