---
title: Đi chợ theo ngày — chế độ cả trường (gộp 2 điểm trường)
status: in-progress
owner: thangnd
jira: G94-524 / BE-FEAT-193
branch: feature/G94-524-BE-FEAT-193-day-market-school
modules: [nutrition]
rules: [NUT-03, NUT-07, NUT-12, NUT-17, NUT-19, AUTH-20]
risk: medium
created: 2026-11-29
updated: 2026-11-29
---
# Đi chợ theo ngày — chế độ cả trường

Nối tiếp `2026-11-11-day-market-sheet.md`. Phần FE làm sau, plan FE riêng.

## Context
PHT phụ trách dinh dưỡng làm chung cho 2 điểm trường; HT cũng xem cả trường. `GET /nutrition/day-market` bắt buộc `campusId` nên mỗi lần chỉ có 1 cơ sở, muốn biết tổng chợ/tiền phải tự cộng. User chốt 29/11/2026: thêm chế độ "Cả trường", BE tính gộp.

## Quyết định (user duyệt plan 29/11/2026)
1. `campusId` không bắt buộc; thiếu ⇒ chế độ cả trường. Không endpoint mới, không migration.
2. Quyền: `CampusAccessPolicy.canReadAllCampuses` (HT, PHT còn phân công — AUTH-20); không đủ ⇒ `CAMPUS_ACCESS_DENIED`.
3. Ngày nghỉ / chưa có thực đơn chung cả trường ⇒ trả trạng thái như chế độ 1 cơ sở, `campuses` rỗng.
4. Gộp từ bảng từng cơ sở (dùng lại `build`): dòng theo thực phẩm cộng `quantity`, `orderQuantity` (đã làm tròn từng cơ sở — mỗi bếp mua riêng, NUT-12), `cost`, phần nhóm tuổi; nhóm tuổi cộng `servings`, `revenue`, `foodBudget`; totals cộng; `balance` null nếu còn cơ sở null.
5. Căn cứ: `CONFIRMED` khi mọi cơ sở đã chốt, ngược lại `FORECAST`; `confirmedAt` = muộn nhất.
6. Chỉ tính cơ sở có suất trong ngày; không cơ sở nào có suất ⇒ `READY` với dòng rỗng (như 1 cơ sở 0 suất).
7. Response thêm `campuses[]` (campusId, name, basis, servings, freshCost, dryCost, cost, foodBudget, balance); 1 cơ sở trả `[]`; cả trường `campusId` = null. Chỉ thêm field ⇒ FE hiện tại không vỡ.

## Tác động
- FE Web: `src/services/freshGoodsApi.js#getDayMarket` vẫn gửi `campusId` ⇒ hành vi cũ giữ nguyên; FE-FEAT sau thêm "Cả trường". APP: không gọi.

## Việc
- [x] Controller: `campusId` `required = false`.
- [x] Service: nhánh cả trường + `DayMarketMerger` gộp.
- [x] DTO: `DayMarketCampus`, field `campuses`.
- [x] Test: unit `DayMarketMergerTest`; integration 2 cơ sở + quyền.
- [x] Docs: OpenAPI snapshot, `docs/modules/nutrition.md` (`docs/api/API_INDEX.md` không đổi: cùng endpoint).

## Progress log
- 2026-11-29: tạo plan, nhánh từ dev 02499274.
- 2026-11-29: xong BE. `DayMarketMergerTest` 4/4, `DayMarketIntegrationTest` 8/8 (thêm 2 ca cả trường), `OpenApiSnapshotTest` 4/4 sau khi cập nhật snapshot (chỉ `campusId` không bắt buộc + `DayMarketCampus`).
