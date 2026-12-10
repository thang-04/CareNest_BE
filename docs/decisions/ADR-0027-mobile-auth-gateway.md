# ADR-0027 — Form đăng nhập Mobile qua gateway BE

- Status: ACCEPTED — user duyệt plan `docs/plans/active/2026-11-29-mobile-owned-login.md` ngày 2026-11-29; triển khai đang thực hiện, chưa xác nhận E2E.
- Date: 2026-11-29.
- Source: user yêu cầu UI đăng nhập thuộc App và chọn hướng giữ Keycloak, gateway BE riêng.
- Related: ADR-0011, ADR-0013, ADR-0022, AUTH-18, AUTH-21, AUTH-28.

## Bối cảnh

Mobile hiện dùng public client `carenest-mobile` với Authorization Code + PKCE. `flutter_appauth` mở trang Keycloak để người dùng nhập mật khẩu. User yêu cầu form số điện thoại/mật khẩu nằm trong Flutter App. Gateway Web đang có chỉ dành cho Web, dùng cookie phiên và kiểm tra role Web; dùng lại nguyên endpoint sẽ sai nền tảng và vòng đời phiên Mobile.

## Quyết định đề xuất

App gửi thông tin đăng nhập qua HTTPS tới endpoint Mobile mới. BE dùng confidential Keycloak client riêng chỉ trên server để xác minh và lấy token; Keycloak tiếp tục quản mật khẩu, chính sách, khóa thử sai và phát token. Token của client gateway Mobile phải được BE nhận diện là nền tảng MOBILE theo claim `azp`, chỉ cho các role AUTH-21. Access token trả cho App; refresh token trả cho App và lưu bằng secure storage. Refresh xoay vòng, logout thu hồi phiên. Client secret không nằm trong App.

Mật khẩu tạm đi theo cơ chế one-use setup capability đã có ở gateway; cần kiểm chứng phần Keycloak extension cho client Mobile mới trước khi chọn endpoint/cấu hình cuối. Không phát phiên trước khi người dùng đặt mật khẩu mới.

Gateway Mobile bật bằng cấu hình riêng sau E2E; bản App cũ dùng PKCE vẫn hoạt động trong giai đoạn chuyển. Khi rollback, tắt gateway mới và giữ tài khoản/phiên hiện có; không thay đổi Web gateway.

## Hệ quả

BE sẽ nhận mật khẩu người dùng trong request đăng nhập. Bắt buộc TLS, không log body hoặc token, không giữ mật khẩu, và kiểm thử trên Keycloak thật. Direct Grant qua gateway là ngoại lệ mới so với ADR-0011; bảo mật phụ thuộc vào triển khai BE và cấu hình client Keycloak. Hợp đồng BE và App phải đổi cùng nhau trước khi phát hành.
