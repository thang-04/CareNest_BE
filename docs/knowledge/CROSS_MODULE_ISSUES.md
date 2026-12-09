# Cross-Module Issues

## Gợi ý nội dung và mục tiêu đích khác phạm vi — 08/11/2026

[BUG-261108-curriculum-target-filter](incidents/BUG-261108-curriculum-target-filter.md) open: source Web lọc nguồn mà chưa lọc đích/checked khi confirm; nguồn BE đã có quan hệ mục D, mục C độc lập. [Thiết kế014](../../specs/014-curriculum-cascade-suggestions/plan.md) dự kiến không đổi transport/DB. Chưa RED runtime hoặc fix, không tự sửa client.

Vấn đề phát sinh do tương tác giữa module hoặc giữa BE ↔ FE/APP. Đọc khi task chạm ≥2 module (L3).

## Rủi ro dự kiến (thiết kế) — CHƯA phải issue thực tế

Dùng làm checklist khi implement/review. Khi xảy ra thật ⇒ tạo incident và link vào đây.

| ID | Module | Rủi ro | Phòng ngừa | Liên quan |
| --- | --- | --- | --- | --- |
| CMR-01 | attendance → nutrition | Điểm danh/báo ăn đổi sau khi số suất đã xác nhận ⇒ số bếp nấu lệch thực tế (stale derived data) | Lịch sử + đánh dấu thay đổi + xác nhận lại; test case trẻ đến muộn | ATT-07, NUT-03, ADR-0005 |
| CMR-02 | nutrition | Bếp/định lượng dùng số chưa xác nhận | Chỉ trả số đã xác nhận; chưa xác nhận trả trạng thái chờ; test | NUT-03, NUT-07 |
| CMR-03 | identity ↔ mọi module | Lọc scope thiếu ở query ⇒ Hiệu phó/GV thấy campus/lớp khác | Scope kiểm tra ở service; test cross-campus bắt buộc | AUTH-07, AUTH-08 |
| CMR-04 | child → attendance/reporting | Trẻ chuyển lớp/campus giữa năm ⇒ thống kê theo lớp hiện tại thay vì lớp tại ngày dữ liệu | Luôn resolve enrollment theo ngày | — |
| CMR-05 | domain → ai-assistance | Dữ liệu định danh trẻ lọt vào prompt/log | Builder input bí danh; test kiểm tra input | AI-04, AI-05 |
| CMR-06 | BE → FE/APP | Đổi DTO/error code mà client không cập nhật | Workflow update-api; CROSS_REPO_MAP | — |
| CMR-07 | attendance → notification | Event gửi trước commit ⇒ thông báo sai khi transaction rollback | Listener sau commit | ADR-0004 |

## Issue thực tế

| ID | Module | Tóm tắt | Incident |
| --- | --- | --- | --- |
| BUG-261007-openapi-create-account-status | BE → FE/APP | OpenAPI tạo tài khoản mô tả 200, source trả 201 | [Incident](incidents/BUG-261007-openapi-create-account-status.md) |
| GAP-261022-fe-auth-not-integrated | BE → FE | FE `dev` chưa ghép auth BE: gọi `/auth/me`, `/users`, `/me/profile` (BE không có), không CSRF/refresh; gateway FE chỉ ở nhánh G94-209 | [Report](../quality/reports/2026-10-22-auth-fe-integration-gap.md) |

| BUG-261103-meal-campus-concurrent-pending | attendance → nutrition | Serialize shared campus/day pending updates before reads | [Incident](incidents/BUG-261103-meal-campus-concurrent-pending.md) |
| FE-BUG-261103-attendance-leave-refresh | BE → FE attendance | Parent leave submit/cancel reconciles teacher drafts safely | [Incident](../../../CareNest_FE/docs/knowledge/incidents/FE-BUG-261103-attendance-leave-refresh.md) |

## Feature012 FE-first compatibility — 07/11/2026

[BUG-261107-edu-required-future-endpoint](incidents/BUG-261107-edu-required-future-endpoint.md): duration endpoint chưa có làm provider FE lỗi404 toàn module. Đã sửa fallback chỉ404/giữ contract legacy và không trộn mock vào dữ liệu API;409 regression tests pass. User xác nhận runtime còn pending.

| BUG-261105-health-pickup-context | BE → FE sức khỏe | Đồng bộ canRecord/giờ trả và liên hệ hồ sơ, giữ POST guard | [Incident](incidents/BUG-261105-health-pickup-context.md) |

| GAP-261110-fe-inspection-contract | BE → FE/APP nutrition | Biên bản kiểm thực, chữ ký ảnh, ghi chú Mẫu 5 đã có API (10/11) nhưng FE Web chạy dữ liệu mẫu (`kitchen-inspection`, `signatures` = `demo`) và App bếp chưa có ô ba trường. Khác mock FE: `{tab}` chữ hoa; lưu nháp gửi `expectedVersion` (lệch ⇒ 6082); M2/M3 một dòng cho mỗi (bữa, khối, món) với `block`, không `{nursery, kindergarten}`; khóa dòng M1 `food:{id}`/`lot:{id}`; ảnh chữ ký trên biên bản tải theo `imageKey`; ghi cần `FOOD_SAFETY_APPROVE` (PHT mặc định có ở cơ sở mình từ V251); kiểm nhận hàng tươi gửi `supplierId` | [Plan BE](../plans/active/2026-11-10-inspection-records-signatures.md), [Plan FE](../../../CareNest_FE/docs/plans/active/2026-11-09-food-sample-records-signatures.md) |
