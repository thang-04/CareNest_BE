---
title: Đăng nhập Mobile bằng form CareNest
status: in-progress
owner: CareNest team
jira: chưa gán
branch: detached HEAD (CareNest_BE-mobile-auth, base 945d0b4f)
modules: [identity-access]
rules: [AUTH-18, AUTH-21, AUTH-28]
risk: high
created: 2026-11-29
updated: 2026-11-29
---
# Đăng nhập Mobile bằng form CareNest

## Context

`CareNest_APP-video/lib/features/auth/presentation/screens/live_login_screen.dart:49` chỉ có nút mở trang đăng nhập ngoài app. `CareNest_APP-video/lib/core/integration/mobile_session.dart:45` dùng `authorizeAndExchangeCode`, vì vậy người dùng nhập mật khẩu trên trang Keycloak. Form số điện thoại/mật khẩu có sẵn ở `login_screen.dart:15` nhưng chưa nối phiên thật. `docs/contracts/AUTH_CONTRACT.md:9,21` hiện chốt Mobile dùng public client + PKCE; gateway `AuthController.java:52` hiện chỉ phục vụ Web và cookie phiên. Yêu cầu mới 29/11/2026: người dùng nhập ngay trên UI của app, Keycloak vẫn xác thực và phát token.

## Quyết định đã chốt

1. Giữ Keycloak làm nơi xác thực, lưu mật khẩu và phát token; UI đăng nhập của Mobile thuộc App — user 2026-11-29.
2. Giữ phân quyền theo nền tảng AUTH-21; token Mobile chỉ dùng các role được phép và `GET /accounts/me` vẫn là nguồn dữ liệu tài khoản.
3. Không dùng endpoint cookie/CSRF của Web làm endpoint Mobile; giữ phiên Web độc lập theo AUTH-28.

## Làm rõ nghiệp vụ

- Actor: phụ huynh, giáo viên, nhân viên bếp; outcome: nhập SĐT và mật khẩu ngay trong App, vào đúng chế độ đã được BE cho phép.
- Flow cũ [B]: nút Đăng nhập → trình duyệt hệ thống → trang Keycloak → quay về App. Flow mới [S]: form App → HTTPS API Mobile → BE xác minh qua Keycloak → App nhận token, tải `/accounts/me`.
- Tài liệu vs yêu cầu: `docs/contracts/AUTH_CONTRACT.md:9,21` và ADR-0011 quy định PKCE, còn yêu cầu mới cần gateway Mobile. Cần cập nhật contract và ADR trước khi code.
- Ảnh hưởng: identity-access, `APP /login`, `POST /mobile/auth/login`, refresh/logout, cấu hình Keycloak và claim `azp`; Web `/auth/**` và dữ liệu tài khoản hiện có vẫn giữ hành vi.

### Câu hỏi mở

Không có câu hỏi nghiệp vụ còn mở. Mã Jira cần gán trước commit theo AGENTS.md.

## Acceptance criteria

- **AC-1** (AUTH-18): App hiển thị ô SĐT/mật khẩu; đăng nhập đúng cho tài khoản Mobile nhận access token và refresh token, tải `/accounts/me`, điều hướng đúng vai trò.
- **AC-2** (AUTH-21): tài khoản chỉ có role Web không vào được App; lỗi đăng nhập không tiết lộ tài khoản có tồn tại hay không.
- **AC-3** (AUTH-18): mật khẩu tạm chỉ mở luồng đặt mật khẩu mới trên UI App, không cấp phiên trước khi hoàn tất.
- **AC-4** (AUTH-28): đăng nhập/đăng xuất Mobile không thay thế hay hủy phiên Web; refresh token Mobile xoay vòng và logout thu hồi phiên.
- **AC-5** (AUTH-21): mật khẩu, refresh token, client secret không xuất hiện trong log; Mobile không giữ client secret; production chỉ dùng HTTPS.

## Key decisions

| Quyết định | Chọn | Phương án khác | Vì sao |
| --- | --- | --- | --- |
| Form đăng nhập | Form Flutter gọi gateway Mobile riêng qua BE, BE gọi Keycloak bằng confidential client riêng | Keycloak theme; public client direct grant | Đúng UI App; secret chỉ ở BE; không mở password grant cho public client |
| Phiên Mobile | Trả access + refresh token trong body cho native App, refresh token ở secure storage; BE không lưu | Cookie Web | App hiện dùng Bearer, không cần cookie/CSRF |
| Nền tảng trong token | Client Keycloak Mobile gateway riêng được BE xếp `MOBILE` theo `azp` | Dùng gateway Web | Tránh role Web và takeover AUTH-28 lẫn vào App |
| Triển khai | Opt-in theo cấu hình; giữ PKCE Mobile đến khi bản mới đã qua E2E | Thay ngay client cũ | Có đường rollback không làm mất tài khoản/phiên |

ADR mới phải ghi rõ ngoại lệ cho Mobile so với ADR-0011 và giới hạn của Direct Grant qua gateway.

## Phases

### Phase 1 — BE contract và gateway Mobile

- Files: M `docs/decisions/ADR-0027-mobile-auth-gateway.md`; C controller/service/config Mobile auth, tests; M `docs/contracts/AUTH_CONTRACT.md`, `SecurityConfig.java`, `application.yml`, Keycloak bootstrap/realm config, `docs/api/openapi.yaml`.
- Steps: (1) Chốt request/response và mã lỗi cho login, refresh, logout, mật khẩu tạm. (2) Viết test failing cho role, token, invalid credentials, session, client `azp`. (3) Thêm confidential client Mobile gateway và API. (4) Kiểm tra Keycloak thật trong môi trường cô lập.
- Tests: AC-1..5 → controller/service integration tests, Keycloak container E2E.
- Exit: `node scripts/verify.mjs` PASS; E2E login/refresh/logout/temporary-password và Web regression PASS.
- Dừng chờ user review.

### Phase 2 — App form và phiên Mobile

- Plan APP: `CareNest_APP-video/docs/plans/active/2026-11-29-mobile-owned-login-client.md`.
- Steps: dùng form hiện có cho route live, gọi hợp đồng mới, giữ refresh token trong secure storage, xử lý mật khẩu tạm và lỗi, giữ logout/restore; test widget/session/router.
- Exit: `node scripts/verify.mjs` PASS; chạy App trên thiết bị/emulator với BE thử nghiệm và đăng nhập cả 3 role PASS.
- Dừng chờ user review.

## Test matrix

| AC | Test | Phase | Kết quả |
| --- | --- | --- | --- |
| AC-1 | BE login/controller + Flutter form/session tests | 1,2 | Unit/widget PASS; BE-to-Keycloak API E2E chưa chạy |
| AC-2 | Web-only role + client `azp` + App message | 1,2 | Unit/Keycloak E2E/Flutter PASS |
| AC-3 | first-login setup Keycloak E2E + Flutter form | 1,2 | Keycloak E2E/Flutter PASS; BE-to-Keycloak API E2E chưa chạy |
| AC-4 | refresh rotation/logout + Web session regression | 1,2 | Keycloak E2E, BE service, APP 514 tests PASS |
| AC-5 | cấu hình/HTTPS/log checks | 1,2 | Unit/Flutter guard/Keycloak E2E PASS; chưa kiểm môi trường phát hành |

## Rủi ro & rollback

| Rủi ro | Giảm thiểu | Rollback |
| --- | --- | --- |
| Gateway Mobile nhận mật khẩu | TLS bắt buộc, không log request, giới hạn thử sai ở Keycloak, secret chỉ ở BE | Tắt opt-in gateway Mobile; App cũ dùng PKCE |
| Lẫn vai trò hoặc phiên Web | Client/`azp` Mobile riêng, test AUTH-21/28 | Tắt client Mobile gateway; giữ Web gateway |
| Refresh token bị lộ | Secure storage, rotation, không log token | Thu hồi phiên Keycloak và về PKCE |

## Validation log

- [x] Tách plan BE và APP vì thay đổi >8 file và 2 repo.
- [x] Ghi rõ consumer Mobile và Web; rule dùng đều CONFIRMED.
- [x] Mỗi AC có test dự kiến; mỗi phase có Exit.
- [x] Chạy `node scripts/check-ai-layer.mjs`: 3 lỗi ở link plan notification cũ trong checkout cô lập, không do plan này; chưa đạt gate toàn repo.
- [ ] Gán mã Jira trước commit.

## Progress log

### 2026-11-29 — BE/APP source đã nối, chờ tích hợp runtime

- Commit: chưa commit.
- BE `node scripts/verify.mjs` → `VERIFY FAIL full | tests 1970 fail 1 err 0 skip 0 | archunit FAIL | snapshot ok | spotless - | 1930s`: duy nhất `MobileAuthService` sai quy ước tên `Impl`. Đã tách interface `MobileAuthService` + `MobileAuthServiceImpl` sau đó; `MobileAuthServiceTest` (5), `MobileAuthControllerTest` (2), `ArchitectureRulesTest` (14) → PASS, kể cả sau bổ sung log an toàn; `OpenApiSnapshotTest` (5) → PASS với Testcontainers sau sửa tên service.
- `node scripts/verify.mjs --quick` sau sửa → `VERIFY FAIL quick | tests 14 fail 0 err 0 skip 0 | archunit ok | snapshot - | spotless FAIL | 34s`: file nền không đổi `WebSessionRevocations.java` đã sai format. Spotless check lọc đúng các file auth vừa sửa → PASS; `git diff --check` → PASS. Full suite chưa chạy lại sau sửa tên service.
- Keycloak extension Maven package/test → PASS; Docker image tag thử nghiệm riêng; `node docker/keycloak/auth/e2e.mjs` → 29/29 PASS trên project cô lập, đã dọn project; gồm Mobile login/first-login/refresh/logout và client PKCE Web/Mobile cũ.
- APP Flutter 3.47.6: `flutter test --no-pub` → 514 PASS; `flutter analyze --no-pub` → no issues; format 327 file, 0 đổi; design check PASS; APK debug build thành công với URL API giả. APP plan ghi chi tiết.
- Chưa kiểm: BE API thật gọi Keycloak thật từ Mobile gateway, App trên Android/emulator (ADB không có thiết bị), cấu hình production/VPS. Code ở hai worktree cô lập, chưa commit/deploy.
- Tiếp: tích hợp BE-to-Keycloak runtime, kiểm trên thiết bị, review thay đổi; gán Jira trước commit.
