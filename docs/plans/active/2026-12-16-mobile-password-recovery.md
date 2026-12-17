---
title: OTP khôi phục mật khẩu cho Mobile
status: in-progress
owner: CareNest team
jira: TBD-4 / BE-FEAT-0
branch: feature/TBD-4-BE-FEAT-0-mobile-password-recovery
modules: [identity-access]
rules: [AUTH-18, AUTH-21]
risk: high
created: 2026-12-16
updated: 2026-12-16
---
# OTP khôi phục mật khẩu cho Mobile

## Context
Người dùng duyệt ngày 16/12/2026 việc bổ sung API và nối ba màn App, không mở Keycloak. Tham chiếu CareNest_APP/docs/plans/active/2026-12-16-mobile-password-recovery.md. Các đường dẫn Java dưới đây tính từ src/main/java/com/carenest.
- config/SecurityConfig.java:106–131 giới hạn API nội bộ và liệt kê chính xác các POST Mobile công khai. controller/account/MobileAuthController.java:23–69 chưa có khôi phục.
- service/account/impl/ParentSmsRecoveryServiceImpl.java:28–44 cấp mật khẩu tạm. Không gọi từ App. service/account/impl/AuthServiceImpl.java:466–497 lọc theo Web, không tái dùng điều kiện này cho App.
- utils/Constants.java:16–18 và service/account/impl/AuthStateStoreImpl.java:44–78 đã có hạn OTP, gửi lại, khóa bản ghi và đếm lần sai.

## Quyết định đã chốt
AUTH-18, AUTH-21 và yêu cầu người dùng 16/12. Phụ huynh dùng SMS đến số đăng nhập, giáo viên và bếp dùng email nhân sự đủ điều kiện. Tài khoản chung dùng cùng mật khẩu. Không có kênh thì hướng dẫn liên hệ trường mà không tiết lộ trạng thái tài khoản. Không thay đổi FE, kích hoạt, đổi mật khẩu tạm, quyền Web hoặc quy trình cấp lại của quản lý.

## Làm rõ nghiệp vụ
Người chưa đăng nhập nhập định danh, nhận OTP, xác minh, đặt mật khẩu rồi đăng nhập lại. BE kiểm tra tài khoản còn hoạt động, đã kích hoạt, đúng vai trò, kênh và liên kết trước khi cấp quyền đổi. Không cho tài khoản chỉ dùng Web khôi phục qua App. Không dùng email liên hệ của phụ huynh.
### Câu hỏi mở
- [x] Người dùng duyệt SecurityConfig và bốn POST ngày 16/12/2026.

## Hợp đồng đề xuất
POST JSON dưới /mobile/auth/password, prefix môi trường. Chỉ App dùng MobileApi.publicJson. Envelope ResponseJson hiện hành. Không gửi mã hay định danh trên URL.
| Path | Body | data khi 200 |
| --- | --- | --- |
| /forgot | identifier | requestId, expiresAt, resendAvailableAt, expiresInSeconds, resendInSeconds |
| /resend | requestId | như forgot |
| /verify | requestId, otp | resetToken, expiresAt |
| /reset | token, newPassword, confirmPassword | null |
Các giá trị thời gian tuyệt đối theo Instant, tương đối theo giây. Dùng cấu trúc dto/account/AuthResponses.java:46–74 và dto/account/AuthRequests.java:27–45. OTP 6 chữ số, ID ngẫu nhiên, mã đặt lại chỉ dùng một lần. 400/1006 mã sai hoặc hết hạn, 429/1007 gửi lại sớm, 409/1008 yêu cầu hết hiệu lực, 400/1009 chính sách mật khẩu, 503/1013 dịch vụ gián đoạn. Không trả lý do tài khoản bị loại.

## Acceptance criteria
- AC-1 AUTH-21. Khi chưa đăng nhập chỉ bốn phương thức POST nêu trên được thêm vào danh sách công khai. Hành vi Web, nội bộ và các URL khác giữ nguyên.
- AC-2 AUTH-18/21. Cùng phản hồi cho định danh hợp lệ dù có tài khoản hay không. Giới hạn theo IP và định danh, không gửi cho tài khoản bị khóa, chưa kích hoạt hoặc không đủ quyền. Gửi lại đổi mã, hạn theo BE. Không đổi mật khẩu trước khi xác minh.
- AC-3 AUTH-21. Chặn dùng chéo mã Web, Mobile và kích hoạt. Xác minh một lần, kiểm tra lại chủ tài khoản khi đổi, từ chối mã đã dùng hoặc hết hạn, thu hồi phiên sau thành công. Không lưu rõ OTP hoặc ghi log dữ liệu xác thực.

## Key decisions
| Quyết định | Chọn | Phương án khác | Vì sao |
| --- | --- | --- | --- |
| Bảo vệ route | Bốn matcher POST chính xác | Mở cả nhóm URL | Giữ nguyên điều kiện cho mọi endpoint khác |
| Trạng thái | Tái sử dụng bảng token và quota, tách khóa băm theo mục đích Mobile | Thêm bảng mới | Hạn chế thay đổi schema, không chia sẻ quyền giữa Web và App |

## Phases
### Phase 1 — API và kiểm thử
Tách công việc theo lớp nếu vượt tám file. Controller, DTO, service, SecurityConfig và test riêng. Cập nhật AUTH_CONTRACT, API_INDEX, OpenAPI và nghiệp vụ. Chạy Maven test tập trung, snapshot, kiểm tra định dạng. Dừng chờ review trước khi ghép client.

## Test matrix
| AC | Rule | Test | Phase | Kết quả |
| --- | --- | --- | --- | --- |
| 1 | AUTH-21 | SecurityConfigTest và OpenApiSnapshotTest | 1 | Đạt cục bộ, nhà cung cấp giả lập |
| 2 | AUTH-18/21 | MobileRecoveryServiceTest cho từng vai trò, tình trạng, quota, resend | 1 | Đạt cục bộ, nhà cung cấp giả lập |
| 3 | AUTH-21 | MobileRecoveryServiceTest cho OTP sai, hết hạn, replay, đổi kênh, thu hồi phiên | 1 | Đạt cục bộ, nhà cung cấp giả lập |

## Rủi ro & rollback
Bảo vệ bí mật và tránh khóa nhầm tài khoản. Không gửi SMS/email thật trong test. Quay lại bản trước và callback cũ khi cần. Không sửa dữ liệu kích hoạt hoặc migration đã có.

## Validation log
- [x] Đã kiểm tra source dev, bốn đường dẫn mới chỉ dành cho App. Chưa có consumer FE.
- [x] AC có test, giữ nguyên envelope và mã lỗi. Không thay dependency.
- [x] Theo AGENTS.md ngày 07/11, kiểm chứng bằng Maven trực tiếp, không dùng harness BE.

## Progress log
2026-12-16. Người dùng duyệt luồng và phạm vi BE/APP. Đã xác định tác động đến SecurityConfig dùng chung, 44 file test import trực tiếp. Chưa chạy E2E.
Trước thay đổi, mvn -o -Dtest=MobileAuthControllerTest,SecurityConfigTest,ParentSmsRecoveryTest test đạt 20/20, không bỏ qua. AccountProvisioningServiceImpl.java:65–66 không bắt buộc email bếp. AuthOperations.java:84 hủy phiên Keycloak khi đổi mật khẩu. Chưa kiểm chứng nhà cung cấp hoặc phiên thật.

### 16/12/2026 — Phase 1 chờ review
- Chưa commit. Bốn POST, service, DTO, SecurityConfig, tài liệu và snapshot đã có trong worktree riêng. Giữ nguyên API Web. Khóa theo mục đích tách token Mobile và Web. Không cấp OTP cho phụ huynh khi dùng FakeSmsGateway.
- Trước thay đổi, SecurityConfigTest#mobileRecoveryPaths trả 401 thay vì đi qua bộ lọc. Sau thay đổi, test đạt. Snapshot tạo bằng -Dopenapi.snapshot.update=true rồi kiểm lại không có cờ cập nhật.
- mvn -o "-Dtest=MobileRecoveryControllerTest,MobileRecoveryServiceTest,SecurityConfigTest,MobileAuthControllerTest,ParentSmsRecoveryTest,ArchitectureRulesTest,OpenApiSnapshotTest,AuthStateStoreIntegrationTest,AuthServiceImplTest,MobileAuthServiceTest" spotless:check "-DspotlessFiles=.*MobileRecovery.*[.]java,.*SecurityConfig.*[.]java" test đạt 107, lỗi 0, bỏ qua 0. PostgreSQL Testcontainers, mock SMS, email và Keycloak. Kiểm tra lượt gửi theo IP và định danh, dùng lại mã, sai mã, đổi liên hệ, hết hạn. Chưa kiểm chứng gửi thật, cấu hình proxy, vô hiệu phiên thực hoặc deploy. App verify 704 đạt trước khi nối giao diện.
- Khác plan ban đầu, giới hạn gửi lại và yêu cầu mới dùng chung thời gian chờ. Khi gửi lại quá sớm, giữ nguyên mã đang dùng. Chờ review trước khi nối client.
