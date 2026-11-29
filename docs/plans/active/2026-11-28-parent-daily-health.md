---
title: Sức khỏe hằng ngày trong Sổ sức khỏe phụ huynh
status: in-progress
owner: CareNest team
jira: G94-180 / BE-FIX-10
branch: fix/G94-180-BE-FIX-10-school-year-scope
modules: [attendance, health]
rules: [HLT-14, HLT-15, PAR-01, AUTH-04, ATT-15]
risk: high
created: 2026-11-28
updated: 2026-11-29
---

# Sức khỏe hằng ngày trong Sổ sức khỏe phụ huynh

Trạng thái: Đã duyệt trong chat ngày 28/11/2026.

## Phạm vi

- HLT-14, HLT-15, PAR-01, AUTH-04, ATT-15. Phụ huynh xem từng lần ghi sức khỏe đã lưu của con theo ngày.
- Bổ sung `recordedAt` và `actions` vào DTO phụ huynh hiện tại. Dùng dữ liệu đã lưu và giữ điều kiện truy cập của API.
- App hiển thị tab Hằng ngày, bộ chọn ngày theo năm học, và ô năm học cạnh tên bé.

## Kiểm chứng

- Kiểm tra nhiều lần ghi cùng ngày, thứ tự mới trước, giờ và xử trí, cùng quyền truy cập.
- Đối chiếu dữ liệu QA qua API phụ huynh và API màn Sức khỏe trong ngày trên web.

## Kết quả

- Maven chạy `ParentAttendanceIntegrationTest` và `ParentAttendanceControllerTest`, 14 test đạt.
- API phụ huynh và API màn web qua cổng 5173 trả cùng giờ ghi, thân nhiệt và xử trí trên một lần ghi kiểm thử.
- Bộ test Flutter cho Sổ sức khỏe, năm học và tuyến phiên thật có 77 test đạt. Kiểm tra toàn App dừng tại cảnh báo có sẵn về `_ComingSoonPage`.
