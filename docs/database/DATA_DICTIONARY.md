# Data Dictionary

> Status: **ĐANG ĐIỀN** — mỗi bảng thêm cùng thay đổi với migration. Nguồn chuẩn cột là file migration trong `src/main/resources/db/migration`.

Format mỗi bảng:

```markdown
## <table_name>  (module: <module>, scope: CAMPUS|CLASS|CHILD|SCHOOL|SYSTEM)
Mục đích: ...
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
Enum/status: ...
Index: ...
```

## user_accounts  (module: identity-access, scope: SYSTEM)
Mục đích: hồ sơ nghiệp vụ của người dùng; nối với danh tính Keycloak qua `keycloak_user_id` (ADR-0011). Migration: `V1__create_user_accounts.sql`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính, dùng làm `userId` trong CareNest | — |
| keycloak_user_id | VARCHAR(36) | không | = claim `sub` của access token; UNIQUE | AUTH-07 |
| username | VARCHAR(100) | không | Username Keycloak; UNIQUE. Phụ huynh = SĐT chuẩn hóa, chỉ đổi khi yêu cầu đổi SĐT được duyệt (`guardian_phone_change_requests`, G94-180/AUTH-21 — entity không ghi cột này, đổi bằng `UserAccountRepository.updateUsername`); nhân sự không được là SĐT (AUTH-18) | AUTH-21 |
| password_changed_at | TIMESTAMPTZ | có | V196: lần đổi/đặt lại mật khẩu gần nhất (đổi, quên, đổi lần đầu, cấp mật khẩu tạm, đổi SĐT đăng nhập, kích hoạt phụ huynh). Access token có `iat` trước giây này bị 401 1002; trả ở `/accounts/me`. Null = chưa ghi nhận. Entity không ghi cột này, đổi bằng `UserAccountRepository.markPasswordChanged` | AUTH_CONTRACT |
| email | VARCHAR(255) | có | Nhân sự: email đăng nhập/khôi phục mật khẩu (có trên Keycloak). Phụ huynh: email liên hệ, có thể null, chỉ lưu ở đây (không gửi Keycloak, không dùng đăng nhập/khôi phục). Không UNIQUE: phụ huynh được trùng email nhân sự | AUTH-18 |
| full_name | VARCHAR(150) | không | Họ tên đầy đủ (= `firstName` bên Keycloak) | — |
| status | VARCHAR(20) | không | `ACTIVE` / `INACTIVE`; INACTIVE bị chặn mọi request | — |
| locked_by_system | BOOLEAN | không | `TRUE` khi hệ thống khóa vì phụ huynh không còn con đang học (`ParentAccountLeftSchoolListener`); mở lại hồ sơ một con thì tự mở (`ParentAccountReadmitListener`). HT/PHT khóa/mở tay ⇒ `FALSE`. Mặc định `FALSE`, tài khoản khóa trước V90 cũng `FALSE` (mở tay) (V90, user chốt 2026-11-11) | CHD-03, CHD-04 |
| primary_role | VARCHAR(20) | có | Bản sao role Keycloak khi CareNest tạo tài khoản (V8); lọc danh sách + kiểm phạm vi quản lý nhân sự; quyền người gọi vẫn theo token. NULL = chưa rõ (chỉ Admin quản lý) | AUTH-15..17 |
| citizen_id | VARCHAR(12) | có | CCCD phụ huynh, khóa nhận diện phụ huynh; UNIQUE, CHECK 12 chữ số (V63). Nhân sự NULL; tài khoản phụ huynh cũ bổ sung khi hồ sơ trẻ ghi CCCD | AUTH-18 |
| photo_key, photo_content_type, photo_size_bytes, photo_updated_at | VARCHAR(255), VARCHAR(30), INTEGER, TIMESTAMPTZ | có (cùng có hoặc cùng null) | Ảnh chân dung (phụ huynh tải khi đăng nhập App lần đầu, bắt buộc; GV đối chiếu người đón). Tệp private S3; key cũ UUID, key mới `avatars/users/user_<id>_<thời gian>_<xxxx>.<đuôi>` (V123 nới 255); JPG/PNG/WEBP, giới hạn theo cấu hình kho (2 MB) (V66) | PCK-02 |
| date_of_birth, gender, address | DATE, VARCHAR(10), VARCHAR(255) | có | Thông tin cá nhân người dùng tự cập nhật ở Hồ sơ cá nhân (V213); `gender` CHECK `MALE`/`FEMALE`. Null = chưa cập nhật | AUTH-29 |
| last_sms_status, last_sms_at | VARCHAR(10), TIMESTAMPTZ | có | V240: lần gửi SMS tài khoản phụ huynh gần nhất (`SENT`/`FAILED`), FE hiện `smsStatus`, `smsAt` trên hồ sơ trẻ; cùng null hoặc cùng có giá trị (`ck_user_accounts_last_sms_pair`). Thay bảng `parent_sms_logs` (V63, bỏ ở V240); không lưu nội dung tin, mật khẩu | L-15 |
| created_at, updated_at | TIMESTAMPTZ | không | Thời điểm tạo/sửa | — |
Không có cột mật khẩu: Keycloak quản lý. Role gốc ở Keycloak (`primary_role` chỉ là bản sao).
V230: `signatures` jsonb `[{id, storageKey, contentType, sizeBytes, defaultSignature, createdAt}]` thay bảng `user_signatures` (SIG-01): tối đa 5 ảnh, đúng một ảnh mặc định khi còn ảnh, `id` duy nhất trong tài khoản (giữ id cũ); `content_type` PNG/JPEG và kích thước do `FileStorage` kiểm; entity `UserSignatureBook` chỉ map `id` + `signatures`. **V232 bỏ cột `signatures`** (SIG-01 bỏ, user chốt 04/12/2026); `inspection_sheets.signature` còn `{signedBy, signedByName, signerName, signedAt, documentVersion}`, `history[]` không còn `imageKey`.
Index: `uk_user_accounts_keycloak_user_id`, `uk_user_accounts_username`, `uk_user_accounts_citizen_id`, `idx_user_accounts_primary_role`.
AUTH-21 đổi tên đăng nhập phụ huynh khi đổi SĐT: làm 2026-11-10 qua yêu cầu được duyệt — `docs/modules/identity-access.md`, plan `2026-11-10-child-edit-withdraw`.

## campuses  (module: school-structure, scope: CAMPUS)
Mục đích: điểm trường của trường duy nhất (ADR-0002). Migration: `V2__create_school_structure.sql`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| code | VARCHAR(30) | không | Mã campus; UNIQUE (service so khớp không phân biệt hoa thường) | — |
| name | VARCHAR(150) | không | Tên hiển thị; UNIQUE theo `LOWER(name)` (V14) | — |
| short_name | VARCHAR(50) | không | Tên ngắn (V14, mặc định `''`) | — |
| address | VARCHAR(255) | không | Địa chỉ (V14, mặc định `''`) | — |
| phone | VARCHAR(20) | có | 8–20 chữ số (V14) | — |
| is_main | BOOLEAN | không | Điểm trường chính; đúng một điểm chính (`uk_campuses_main` unique một phần) (V14) | — |
| status | VARCHAR(20) | không | `ACTIVE` / `INACTIVE` (ngừng hoạt động) (V25) | CFG-CP-01 |
| deactivated_at | TIMESTAMPTZ | có | Lúc ngừng hoạt động gần nhất (V25) | CFG-CP-01 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Không xóa được điểm trường chính, điểm trường có lớp hoặc có phân công nhân sự (dùng ngừng hoạt động).

## school_years  (module: school-structure, scope: SCHOOL)
Mục đích: năm học; lớp gắn với 1 năm học. Migration: V2.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| name | VARCHAR(20) | không | Vd. `2026-2027`; UNIQUE | — |
| start_date, end_date | DATE | không | CHECK `end_date > start_date`; service chặn chồng khoảng ngày với năm khác | — |
| status | VARCHAR(20) | không | `PLANNED` / `ACTIVE` / `CLOSED` (V13, mặc định `PLANNED`); CLOSED chỉ đọc | — |
| semester1_start, semester1_end, semester2_start, semester2_end | DATE | có | Thời gian HK I, HK II do Hiệu trưởng chọn (V44 semester1_end, V48 3 cột còn lại); CHECK `ck_school_years_semesters`: cả 4 NULL, hoặc start_date ≤ HK I bắt đầu ≤ HK I kết thúc < HK II bắt đầu ≤ HK II kết thúc ≤ end_date | — |
| prep_date | DATE | có | Ngày mở chuẩn bị (V118): từ ngày này năm PLANNED mở cho GV xem lớp, trẻ đã xếp, soạn giáo án; NULL (dòng tạo ngoài service) ⇒ 1 tháng trước start_date; CHECK `ck_school_years_prep_date` prep_date ≤ start_date | CFG-YR-05 |
| activated_at, activated_by | TIMESTAMPTZ, BIGINT FK user_accounts | có | Lúc/người kích hoạt (V13) | AUTH-01 |
| closed_at, closed_by | TIMESTAMPTZ, BIGINT FK user_accounts | có | Lúc/người kết thúc; kích hoạt năm mới tự đóng năm ACTIVE cũ (V13) | AUTH-01 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Index: `uk_school_years_active` (unique một phần `WHERE status = 'ACTIVE'`) ⇒ tối đa một năm ACTIVE.

## school_holidays  (module: school-structure, scope: SCHOOL)
Mục đích: đợt nghỉ (lễ, Tết…) của năm học; các ngày trong đợt không tính là ngày học dù là thứ 2–6. Migration: V70.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| school_year_id | BIGINT FK school_years (xóa theo năm) | không | Năm học | SCH-05 |
| start_date / end_date | DATE | không | Từ ngày – đến ngày (CHECK end ≥ start); trong năm học, ≤ 31 ngày, không chồng đợt (service) | SCH-05 |
| name | VARCHAR(100) | không | Tên đợt nghỉ | SCH-05 |

## class_monthly_comments  (module: learning-observation, scope: CLASS)
Mục đích: nhận xét chung cả lớp theo tháng. Migration: V72. **Đã bỏ tính năng 14/11/2026 (OBS-26):** bảng giữ dữ liệu cũ, không còn entity / API; xóa bảng bằng migration riêng nếu team chốt.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| classroom_id / campus_id / school_year_id | BIGINT FK | không | Lớp; UNIQUE `(classroom_id, month)` | OBS-26 |
| month | DATE | không | Ngày 1 của tháng | OBS-26 |
| draft_content | TEXT | có | Nháp hệ thống viết từ số liệu tháng | OBS-26 |
| content | VARCHAR(3000) | có | Nội dung GV lưu / xác nhận | OBS-26 |
| confirmed_by / confirmed_at | BIGINT, TIMESTAMPTZ | có | Người, lúc xác nhận; có thì không sửa | OBS-26 |
| updated_by / updated_at / version | BIGINT, TIMESTAMPTZ, BIGINT | có / không | Lần lưu gần nhất, khóa lạc quan | OBS-26 |

## weekly_comments  (module: learning-observation, scope: CHILD)
Mục đích: nhận xét tuần theo trẻ gửi phụ huynh. Migration: V129.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| child_id / classroom_id / campus_id / school_year_id | BIGINT FK | không | Trẻ, lớp viết; UNIQUE `(child_id, week_start)` | OBS-29 |
| week_start | DATE | không | Thứ Hai của tuần (CHECK ISODOW = 1) | OBS-29 |
| content | TEXT | không | Nội dung, tối đa 2000 ký tự (CHECK) | OBS-29 |
| status | VARCHAR(10) | không | `DRAFT` / `SENT`; SENT thì khóa | OBS-29 |
| draft_source | VARCHAR(10) | không | `TEMPLATE` / `AI` / `MANUAL`: nguồn bản nháp | OBS-29 |
| sent_by / sent_at | BIGINT, TIMESTAMPTZ | có | Người, lúc gửi; có ⇔ SENT (CHECK) | OBS-29 |
| ai_reviewed_at | TIMESTAMPTZ | có | Lần đầu GV xem / sửa nháp AI; null = chưa xem, chặn "Gửi tất cả"; viết lại nháp đặt null (V179, Cần chốt 24/11/2026) | OBS-29 |
| created_* / updated_* / version | BIGINT, TIMESTAMPTZ, BIGINT | có / không | Người tạo, lần lưu gần nhất, khóa lạc quan | OBS-29 |

## weekly_comment_unlocks  (module: learning-observation, scope: CLASS)
Mục đích: mở lại nhận xét tuần đã khóa của một lớp – tuần tới hạn (HT / PHT có quyền mở lại đánh giá), như `assessment_day_unlocks`. Migration: V131 (thay `weekly_comment_reopens` của V130, đã bỏ).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| classroom_id / campus_id | BIGINT FK | không | Lớp, điểm trường | OBS-29 |
| week_start | DATE | không | Thứ Hai của tuần (CHECK ISODOW = 1) | OBS-29 |
| valid_until | TIMESTAMPTZ | không | Mở đến; kết thúc sớm ⇒ = lúc thu hồi | OBS-29 |
| reason | VARCHAR(300) | không | Lý do, không trống (CHECK) | OBS-29 |
| unlocked_by / unlocked_at, revoked_by / revoked_at | BIGINT FK, TIMESTAMPTZ | có (revoked) | Người, lúc mở; người, lúc kết thúc sớm | OBS-29 |
Index: `idx_weekly_comment_unlocks_class_week (classroom_id, week_start)`, `idx_weekly_comment_unlocks_at (unlocked_at DESC)`.

## evaluation_unlocks  (module: learning-observation, scope: CLASS)
Mục đích: mở lại đánh giá cuối chủ đề / học kỳ / cuối năm đã khóa của một lớp – kỳ tới hạn (HT / PHT có quyền mở lại đánh giá), như `weekly_comment_unlocks`. Migration: V133.
| Column | Type | Null | Ý nghĩa | Rule ID |
|---|---|---|---|---|
| id | BIGSERIAL PK | không | Khóa | OBS-30 |
| kind | VARCHAR(20) | không | `THEME` / `SEMESTER` / `YEAR` (CHECK) | OBS-30 |
| classroom_id / campus_id | BIGINT FK | không | Lớp, điểm trường | OBS-30 |
| period_key | VARCHAR(40) | không | THEME: dòng gốc chủ đề; SEMESTER: `1` / `2`; YEAR: `Y` | OBS-30 |
| valid_until | TIMESTAMPTZ | không | Mở đến; kết thúc sớm ⇒ = lúc thu hồi | OBS-30 |
| reason | VARCHAR(300) | không | Lý do, không trống (CHECK) | OBS-30 |
| unlocked_by / unlocked_at, revoked_by / revoked_at | BIGINT FK, TIMESTAMPTZ | có (revoked) | Người, lúc mở; người, lúc kết thúc sớm | OBS-30 |

## weekly_comment_revisions  (module: learning-observation, scope: CHILD)
Mục đích: GV sửa bản đã gửi (trong hạn hoặc khi được mở lại) ⇒ lưu nội dung đã gửi trước đó. Migration: V131.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| weekly_comment_id | BIGINT FK weekly_comments | không | Bản nhận xét | OBS-29 |
| previous_content / previous_sent_at / previous_sent_by | TEXT, TIMESTAMPTZ, BIGINT FK | không | Nội dung, lúc gửi, người gửi trước khi sửa | OBS-29 |
| changed_by / changed_at | BIGINT FK user_accounts, TIMESTAMPTZ | không | Người, lúc sửa | OBS-29 |
Index: `idx_weekly_comment_revisions_comment (weekly_comment_id)`.

## attendance_cutoffs  (module: school-structure, scope: SCHOOL)
Mục đích: giờ chốt điểm danh/báo ăn theo năm học (ATT-06, P-03 để cấu hình). Migration: `V17__create_attendance_cutoffs.sql`. Mỗi lần lưu thêm một dòng (lịch sử); giờ chốt của ngày D = dòng có `effective_from` ≤ D gần nhất, cùng ngày lấy dòng lưu sau. Xóa năm học PLANNED xóa luôn các dòng của năm đó. V209: `cancelled_at`, `cancelled_by` (FK `user_accounts`) — lịch chưa tới ngày áp dụng bị HT hủy; dòng đã hủy không được đọc khi tính giờ chốt.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| school_year_id | BIGINT FK school_years | không | Năm học | — |
| cutoff_time | TIME | không | Giờ chốt (HH:mm) | ATT-06 |
| effective_from | DATE | không | Ngày bắt đầu áp dụng, nằm trong năm học | ATT-06 |
| note | VARCHAR(500) | không | Ghi chú lần đổi | — |
| latest_afternoon_arrival | TIME | không | Giờ đến muộn nhất buổi chiều của trẻ nghỉ sáng, sau `cutoff_time`; mặc định 14:00 (V149) | ATT-13 |
| created_by | BIGINT FK user_accounts | có | Người đặt | — |
| created_at | TIMESTAMPTZ | không | Lúc đặt | — |
Index: `idx_attendance_cutoffs_school_year_id (school_year_id, effective_from)`.

## school_appearance  (module: school-structure, scope: SCHOOL)
Mục đích: tranh nền giao diện dùng chung cho cả trường (Hiệu trưởng/Phó hiệu trưởng đổi, mọi người dùng đọc). Migration: `V204__create_school_appearance.sql`. Bảng chỉ có một dòng `id = 1`; chưa có dòng = mặc định (AUTO, bật cả 20 tranh, ghim T0).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | SMALLINT | không | Luôn = 1 (CHECK) | — |
| mode | VARCHAR(20) | không | FIXED / AUTO / DAILY_RANDOM | — |
| pinned_scene_id | VARCHAR(8) | không | Mã tranh ghim (dùng khi FIXED) | — |
| enabled_scene_ids | text[] | không | Mã các tranh đang bật, ít nhất một | — |
| updated_by | BIGINT FK user_accounts | có | Người lưu gần nhất | — |
| updated_at | TIMESTAMPTZ | không | Lúc lưu gần nhất | — |

## classrooms  (module: school-structure, scope: CLASS)
Mục đích: lớp của một campus trong một năm học (năm sau là lớp khác ⇒ phân công cũ không tự áp). Migration: V2.
Lưu ý SCH-02 (khảo sát team 27/10): trường giữ lớp qua các năm, có thể đổi tên, thêm lớp mới khi cần; mô hình "mỗi năm một bản ghi lớp" hiện tại cần chức năng chuyển năm hoặc đổi thiết kế — chờ thiết kế school-structure. Chưa có cột nhóm tuổi (SCH-01) và phòng (SCH-03).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| campus_id | BIGINT FK campuses | không | Campus của lớp | AUTH-02 |
| school_year_id | BIGINT FK school_years | không | Năm học | — |
| name | VARCHAR(100) | không | UNIQUE cùng `(school_year_id, campus_id)` | — |
| age_group_id | BIGINT FK age_groups | có | Nhóm tuổi của lớp (V10); GV xem kế hoạch năm của nhóm tuổi các lớp mình dạy | EDU-06 |
| room_id | BIGINT FK rooms | có | Phòng học của lớp (V15); một phòng chỉ cho một lớp mỗi năm học (`uk_classrooms_school_year_room`, V16) | — |
| capacity | SMALLINT | có | Sĩ số tối đa (V16); API bắt buộc, ≤ min(`age_groups.max_class_size`, `rooms.capacity`), ≥ số trẻ đang học | — |
| status | VARCHAR(20) | không | `ACTIVE` / `CLOSED` (V16); đóng cùng năm học | — |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Index: `idx_classrooms_campus_id`, `idx_classrooms_age_group_id`, `idx_classrooms_room_id`. Tên lớp so khớp không phân biệt hoa thường trong cùng năm + điểm trường (service). Lớp có trẻ không đổi nhóm tuổi; có trẻ/GV không đổi điểm trường; có trẻ không xóa được.

## rooms  (module: school-structure, scope: CAMPUS)
Mục đích: phòng của điểm trường (phòng học, bếp, phòng chức năng, phòng ban, kho). Migration: `V15__create_rooms.sql`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| campus_id | BIGINT FK campuses | không | Điểm trường | AUTH-02 |
| code | VARCHAR(20) | không | Mã/số phòng (vd. `P.101`); UNIQUE `(campus_id, LOWER(code))` khi chưa xóa | — |
| name | VARCHAR(50) | không | Tên phòng; UNIQUE `(campus_id, LOWER(name))` khi chưa xóa | — |
| room_type | VARCHAR(20) | không | `CLASS` / `KITCHEN` / `FUNCTION_ROOM` / `DEPARTMENT` / `STORAGE` | — |
| capacity | SMALLINT | có | Sức chứa; bắt buộc với `CLASS`; không hạ dưới sĩ số tối đa của lớp năm chưa kết thúc đang dùng | — |
| manager_user_id | BIGINT FK user_accounts | có | Người phụ trách (nhân sự của điểm trường); phòng học không lưu (= GV chủ nhiệm) | — |
| status | VARCHAR(20) | không | `ACTIVE` / `INACTIVE` / `DELETED` (xóa mềm khi lớp năm cũ còn trỏ tới) | — |
| note | VARCHAR(500) | không | Ghi chú | — |
| deleted_at | TIMESTAMPTZ | có | Lúc xóa mềm | — |
| created_at, updated_at | TIMESTAMPTZ | không | | — |

## staff_assignments  (module: school-structure, scope: theo `staff_role`)
Mục đích: phân công nhân sự — nguồn scope của BGH/GV/bếp (ADR-0003). Migration: V2.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| user_id | BIGINT FK user_accounts | không | Nhân sự được phân công | — |
| staff_role | VARCHAR(30) | không | `PRINCIPAL` / `VICE_PRINCIPAL` / `TEACHER` / `KITCHEN_STAFF` / `AGE_GROUP_TEAM_LEADER` (V10) | AUTH-01..03, 05, EDU-02 |
| campus_id | BIGINT FK campuses | có | Bắt buộc với VICE_PRINCIPAL/KITCHEN_STAFF, NULL với vai trò khác | AUTH-02, AUTH-05 |
| classroom_id | BIGINT FK classrooms | có | Bắt buộc với TEACHER, NULL với vai trò khác | AUTH-03 |
| age_group_id | BIGINT FK age_groups | có | Bắt buộc với AGE_GROUP_TEAM_LEADER, NULL với vai trò khác (V10) | EDU-02 |
| valid_from | DATE | không | Ngày bắt đầu hiệu lực (tính cả ngày này) | — |
| valid_to | DATE | có | Ngày kết thúc (tính cả ngày này); NULL = đang hiệu lực | — |
| is_homeroom | BOOLEAN | không | GV chủ nhiệm (chỉ TEACHER; mỗi lớp 2 GV, 1 chủ nhiệm) (V18) | — |
| is_substitute | BOOLEAN | không | GV dạy thay: không tính vào giới hạn một lớp dạy chính/năm; chỉ TEACHER và bắt buộc `valid_to` (`ck_staff_assignments_substitute`, V42) | AUTH-24 |
| school_year_id | BIGINT FK school_years | có | Năm học của phân công tổ trưởng (1 tổ trưởng/nhóm tuổi/năm, toàn trường) (V18); NULL với phân công cũ | EDU-02 |
| assigned_by | BIGINT FK user_accounts | có | Người phân công (V18); ghi ở mọi đường phân công qua API (`PUT /classes/{id}/teachers`, tổ trưởng, `/staff-assignments`, tạo tài khoản); null = seed/dữ liệu cũ | AUTH-24 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Ràng buộc: `ck_staff_assignments_scope` (đúng cột scope theo vai trò), `ck_staff_assignments_valid_range`, `ck_staff_assignments_homeroom`. Kết thúc phân công = đặt `valid_to`, không xóa (giữ lịch sử); phân công chưa từng có hiệu lực (bắt đầu từ hôm nay/ngày đầu năm sắp tới) thì xóa. Phân công qua API: từ max(hôm nay, ngày đầu năm học) tới ngày cuối năm học. Phân công GV có `valid_to` trước ngày cuối năm học của lớp = dạy thay (AUTH-24, không tính luật một lớp dạy chính/năm).
Index: `user_id`, `campus_id`, `classroom_id`, `age_group_id`, `school_year_id`.

## teacher_work_campuses  (module: school-structure, scope: CAMPUS)
Mục đích: cơ sở công tác của giáo viên, có ngay khi tạo tài khoản, chưa cần lớp (AUTH-15, chốt 21/11/2026). PHT/bếp không có dòng ở đây (cơ sở = điểm trường phân công). Migration: V168 (backfill theo lớp dạy chính gần nhất, không lấy dạy thay; GV chưa từng có lớp để trống).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| user_id | BIGINT PK FK user_accounts | không | Giáo viên | AUTH-15 |
| campus_id | BIGINT FK campuses | không | Cơ sở công tác; xếp dạy chính lớp ở cơ sở khác ⇒ chuyển theo lớp | AUTH-15 |
| updated_by | BIGINT FK user_accounts | có | Người đặt/chuyển gần nhất; NULL = backfill | — |
| updated_at | TIMESTAMPTZ | không | | — |
Đổi/thu hồi vai trò khỏi GV ⇒ xóa dòng. Danh bạ GV (`GET /teacher-assignments`) lấy điểm trường từ đây, chưa có thì theo lớp gần nhất.
Index: `campus_id`.

## age_groups  (module: school-structure, scope: SCHOOL)
Mục đích: nhóm tuổi (khối) dùng chung toàn trường. Migration: `V10__create_age_groups.sql`, seed 4 nhóm `ag-2`..`ag-5` theo UI.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| code | VARCHAR(20) | không | Mã ổn định (`ag-3`); UNIQUE | — |
| name | VARCHAR(100) | không | Tên đầy đủ, vd. `Mẫu giáo bé (3–4 tuổi)` | — |
| short_name | VARCHAR(50) | không | Tên ngắn, vd. `Mẫu giáo bé` | — |
| sort_order | SMALLINT | không | Thứ tự hiển thị | — |
| age_from_months, age_to_months | SMALLINT | có | Độ tuổi theo tháng, khoảng `[from, to)` trong 0–72; các nhóm không chồng nhau (service) (V16) | — |
| meal_sessions | VARCHAR(40) | không | Bữa trong ngày `MORNING,LUNCH,AFTERNOON` (V16, chuỗi rỗng = chưa cấu hình) | — |
| max_class_size | SMALLINT | có | Sĩ số tối đa mỗi lớp (V16); không hạ dưới sĩ số/số trẻ lớp năm chưa kết thúc | — |
| nutrition_note | VARCHAR(500) | không | Ghi chú dinh dưỡng (V16) | — |
| nutrition_enabled | BOOLEAN | không | Nhóm có tham gia soạn thực đơn/AI không; mặc định `TRUE`. HT bật/tắt độc lập với ngày hiệu lực định mức; tắt không đổi lớp, điểm danh, lịch sử thực đơn (V241, thay bảng `nutrition_group_settings` V170) | — |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
V16 điền số liệu cho `ag-2`..`ag-5` theo dữ liệu mẫu FE. Tên UNIQUE theo `LOWER(name)`. Không xóa nhóm có lớp hoặc tổ trưởng.

## school_year_rooms / school_year_campuses / school_year_age_groups  (module: school-structure, scope: SCHOOL)
Mục đích: bản chụp phòng, điểm trường, nhóm tuổi lúc năm học kết thúc (CFG-YR-02). Xem năm đã kết thúc đọc bản chụp; sửa/xóa ở năm sau không đổi năm cũ. Migration: `V20__create_school_year_snapshots.sql` (tạo bản chụp cho năm đã kết thúc trước V20: phòng theo `created_at`/`deleted_at`, các trường khác lấy giá trị lúc chạy migration).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| school_year_id | BIGINT FK school_years (ON DELETE CASCADE) | không | Năm học được chụp; UNIQUE cùng id gốc | CFG-YR-02 |
| room_id / campus_id / age_group_id | BIGINT | không | Id bản ghi gốc (không FK: gốc có thể bị xóa hẳn) | — |
| các cột còn lại | như bảng gốc | | Giá trị lúc kết thúc năm (mã, tên, loại, sức chứa, người phụ trách, trạng thái, địa chỉ, bữa ăn, sĩ số tối đa…) | — |
Ghi khi năm chuyển CLOSED (kết thúc tay hoặc tự đóng khi kích hoạt năm mới), trong cùng transaction.

## school_year_campus_members  (module: school-structure, scope: SCHOOL)
Mục đích: danh sách điểm trường riêng của từng năm học (Cần chốt 22/10/2026), như `school_year_age_group_members`. Thêm điểm trường ở năm đang chọn chỉ thêm vào năm đó; xóa ở một năm chỉ bỏ khỏi năm đó (còn lớp / PHT / phòng năm đó thì chặn), không còn năm nào thì xóa hẳn (chỉ khi chưa có dữ liệu). Tạo năm mới chép danh sách của năm gần nhất; lớp và phòng chỉ mở ở điểm trường của năm. Migration: `V151__school_year_campus_members.sql`, `V152__school_year_campus_info.sql`, `V154__school_year_config_per_year.sql`, `V180__school_year_campus_main.sql`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| school_year_id | BIGINT FK school_years (ON DELETE CASCADE) | không | Năm học; PK cùng campus_id | — |
| campus_id | BIGINT FK campuses (ON DELETE CASCADE) | không | Điểm trường | — |
| code | VARCHAR(30) | không | Mã của năm; unique không phân biệt hoa thường trong cùng năm | — |
| name | VARCHAR(150) | không | Tên của năm; unique không phân biệt hoa thường trong cùng năm | — |
| short_name | VARCHAR(50) | không | Tên ngắn của năm | — |
| address | VARCHAR(255) | không | Địa chỉ của năm | — |
| phone | VARCHAR(20) | có | SĐT của năm (V152) | — |
| status | VARCHAR(20) | không | `ACTIVE` / `INACTIVE` của năm; `campuses.status` = trạng thái năm đang hoạt động | CFG-CP-01 |
| is_main | BOOLEAN DEFAULT FALSE | không | Điểm trường chính của năm (V180, Cần chốt 24/11/2026); tối đa một dòng `TRUE` mỗi năm (unique một phần `uk_year_campus_main`). Đổi ở năm nào chỉ năm đó đổi; `campuses.is_main` = điểm chính của năm đang hoạt động (đồng bộ khi sửa năm đang hoạt động và khi kích hoạt năm). Bản chụp đóng năm lấy cờ này | — |

## school_year_room_members  (module: school-structure, scope: SCHOOL)
Mục đích: phòng / phòng ban của từng năm học còn mở (Cần chốt 19/11/2026): thêm, sửa, ngừng, xóa ở năm nào chỉ năm đó. `rooms` giữ thông tin năm đang hoạt động cho module khác; kích hoạt năm áp phòng của năm mới, phòng không có trong năm mới ngừng sử dụng. Năm đã kết thúc vẫn đọc bản chụp `school_year_rooms`. Tạo năm mới chép từ năm gần nhất. Migration: `V154__school_year_config_per_year.sql`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| school_year_id | BIGINT FK school_years (ON DELETE CASCADE) | không | Năm học; PK cùng room_id | — |
| room_id | BIGINT FK rooms (ON DELETE CASCADE) | không | Phòng | — |
| campus_id | BIGINT FK campuses; FK ghép tới school_year_campus_members | không | Điểm trường phải có trong chính năm của phòng | — |
| code, name | như `rooms` | không | Unique không phân biệt hoa thường trong cùng điểm trường – năm | — |
| room_type, capacity, status | như `rooms` | (như rooms) | Giữ cùng CHECK loại phòng, trạng thái và sức chứa như bảng `rooms` | — |
| manager_user_id | BIGINT FK user_accounts | có | Người phụ trách; có index cho tra cứu ngược | — |
| note | VARCHAR(500) | không | Ghi chú của năm | — |

## school_year_age_group_members  (module: school-structure, scope: SCHOOL)
Mục đích: danh sách nhóm tuổi riêng của từng năm học (Cần chốt 22/10/2026). Thêm, xóa nhóm tuổi ở năm nào chỉ đổi năm đó; mã nhóm (`age_groups.id`) giữ nguyên cho kế hoạch giáo dục, thực đơn, sức khỏe. Tạo năm mới sao chép danh sách của năm gần nhất; sao chép lớp mang nhóm tuổi sang năm đích; bản chụp lúc đóng năm chỉ chụp nhóm của năm. Năm chưa có dòng nào thấy cả danh mục. Migration: `V148__school_year_age_group_members.sql` (năm đã đóng theo bản chụp, năm còn mở nhận cả danh mục).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| school_year_id | BIGINT FK school_years (ON DELETE CASCADE) | không | Năm học; PK cùng age_group_id | CFG-YR-02 |
| age_group_id | BIGINT FK age_groups (ON DELETE CASCADE) | không | Nhóm tuổi dùng trong năm | — |
| name, short_name, meal_sessions, nutrition_note | như `age_groups` | không | Thông tin riêng của năm; tên unique không phân biệt hoa thường trong năm | — |
| age_from_months, age_to_months, max_class_size | như `age_groups` | có | Giữ cùng CHECK khoảng tuổi và sĩ số dương như bảng `age_groups` | — |

## children  (module: child, scope: CHILD)
Mục đích: hồ sơ gốc của trẻ. Migration: `V3__create_children.sql`, `V10__child_enrollment_guardian_accounts.sql`, `V146__child_meal_registered.sql`, `V185__child_start_date.sql`, `V188__child_start_date_from_first_class.sql`, `V189__child_scheduled_leave.sql`. Dữ liệu nhạy cảm — không log họ tên/ngày sinh.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| code | VARCHAR(20) | không | Mã trẻ `HS` + 2 số cuối năm tiếp nhận + số thứ tự trong năm (≥3 chữ số, vd. `HS26001`); UNIQUE; số thứ tự lấy từ `child_code_sequences` | — |
| full_name | VARCHAR(150) | không | Họ tên (API nhận ≤100) | — |
| date_of_birth | DATE | không | Ngày sinh | — |
| gender | VARCHAR(10) | có (xem dưới) | `MALE` / `FEMALE`; bắt buộc với hồ sơ mới/sửa | CHD-08 |
| status | VARCHAR(20) | không | `ACTIVE` (đang học) / `PENDING_PLACEMENT` (chờ xếp lớp) / `LEFT` (đã nghỉ học) | CHD-03 |
| intake_campus_id | BIGINT FK campuses | có | Điểm trường của trẻ chưa có lớp (bắt buộc khi `PENDING_PLACEMENT`); có lớp thì điểm trường theo lớp (enrollment) | CHD-02 |
| enrolled_on | DATE | không | Ngày tiếp nhận | — |
| left_on, left_reason | DATE, VARCHAR(300) | có | Ngày, lý do nghỉ học; có đúng khi `LEFT`, mở lại hồ sơ xóa cả hai; `left_on ≥ enrolled_on` | CHD-03 |
| readmitted_on | DATE | có | Ngày mở lại hồ sơ gần nhất | CHD-03 |
| scheduled_leave_on, scheduled_leave_reason, scheduled_leave_by | DATE, VARCHAR(300), BIGINT FK user_accounts | có | Lịch nghỉ học chưa tới ngày (V189, user chốt 2026-11-25): trẻ vẫn `ACTIVE` tới ngày đó; job 00:05 (và lần chạy lúc khởi động) đổi trẻ sang `LEFT` rồi xóa cả ba cột; hủy lịch cũng xóa ba cột. Ba cột cùng null hoặc `on` và `reason` cùng có giá trị (`ck_children_scheduled_leave`); `LEFT` thì không còn lịch (`ck_children_scheduled_leave_not_left`); index một phần `idx_children_scheduled_leave_on` cho job | CHD-03, CHD-04 |
| start_date | DATE | có | Ngày bắt đầu đi học chọn khi tiếp nhận / mở lại hồ sơ (năm sau = ngày bắt đầu đã đăng ký); khác `enrolled_on` (ngày tiếp nhận). null = chưa có ngày (hồ sơ cũ chưa vào lớp; comment cột ở V185 "null = hồ sơ cũ" giữ nguyên vì migration đã commit); trẻ Chờ xếp lớp chưa có ngày thì xếp lớp lần đầu ghi ngày vào lớp; thay lịch vào lớp đầu tiên chưa bắt đầu (trẻ chưa học ngày nào từ lần tiếp nhận / mở lại hồ sơ này) mà ngày trùng ngày lớp bị thay ⇒ theo ngày vào lớp mới; hủy lịch vào lớp giữ nguyên (user chốt 2026-11-25); V188 điền cho hồ sơ cũ | G94-180/CHD-14 |
| photo_key, photo_content_type, photo_size_bytes, photo_updated_at | VARCHAR(255), VARCHAR(30), INTEGER, TIMESTAMPTZ | có (cùng có hoặc cùng null) | Ảnh chân dung tùy chọn khi tiếp nhận; private S3, JPG/PNG/WEBP ≤2 MiB; CHECK metadata hoàn chỉnh, V80. Ảnh ChildGuardian tách ảnh tài khoản và đọc theo id ổn định. | CHD-02, PCK-02 |
| meal_registered | BOOLEAN | không | Cờ "Báo ăn": trẻ ăn ở trường, mặc định TRUE; FALSE ⇒ không khai dị ứng/chế độ ăn, không có suất ăn (dữ liệu đã có giữ nguyên). Migration V144 | CHD-13 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Ràng buộc: `ck_children_status`, `ck_children_gender`, `ck_children_left`, `ck_children_left_on`, `ck_children_scheduled_leave`, `ck_children_scheduled_leave_not_left`; `ck_children_complete` (có giới tính, chờ xếp lớp thì có điểm trường) là **NOT VALID**: áp cho mọi dòng thêm/sửa, không kiểm trẻ có trước V63 (chỉ dữ liệu demo — trẻ đó phải nhập đủ khi sửa hồ sơ). V63 sinh `code`, `status`, `enrolled_on`, `intake_campus_id` cho trẻ có sẵn (plan mục 3.9).
FE đọc `campusId` của trẻ = điểm trường theo lớp nếu có lớp, không thì `intake_campus_id`.
Index: `uk_children_code`, `idx_children_intake_campus_id`, `idx_children_date_of_birth` (kiểm trùng hồ sơ — CHD-04).

## child_code_sequences  (module: child, scope: SCHOOL)
Mục đích: số thứ tự mã trẻ theo năm; giao dịch tiếp nhận tăng bằng upsert nên nhiều người lưu cùng lúc không cấp trùng mã. Migration: V63.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| code_prefix | VARCHAR(10) PK | không | `HS` + 2 số cuối năm, vd. `HS26` | — |
| last_number | INTEGER | không | Số thứ tự đã cấp gần nhất; CHECK > 0 | — |

## class_placements  (module: child, scope: CLASS)
Mục đích: xếp lớp năm học mới — kết quả dự kiến của trẻ đang học ở năm ACTIVE cho năm PLANNED; áp dụng vào `enrollments` khi kích hoạt năm. Migration: `V19__create_class_placements.sql`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| school_year_id | BIGINT FK school_years | không | Năm học mới (PLANNED) | — |
| child_id | BIGINT FK children | không | Trẻ; UNIQUE `(school_year_id, child_id)` | — |
| from_classroom_id | BIGINT FK classrooms | không | Lớp năm cũ lúc xếp | — |
| action | VARCHAR(20) | không | `PROMOTE` / `STAY` / `LEAVE` / `GRADUATE` | — |
| to_classroom_id | BIGINT FK classrooms | có | Lớp năm mới; bắt buộc với PROMOTE/STAY, NULL với LEAVE/GRADUATE (`ck_class_placements_to_classroom`) | — |
| updated_by | BIGINT FK user_accounts | có | Người xếp | — |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
FK `school_year_id` ON DELETE CASCADE (xóa năm PLANNED xóa bản xếp lớp). Trẻ của lớp cũ chưa có nhóm tuổi chỉ được LEAVE. Khi kích hoạt: enrollment cũ kết thúc hôm trước ngày bắt đầu (max(hôm nay, ngày đầu năm)); PROMOTE/STAY tạo enrollment mới từ ngày đó.

## enrollments  (module: child, scope: CLASS)
Mục đích: trẻ học lớp nào theo thời gian; campus của trẻ suy từ lớp tại ngày cần xét. Migration: V3.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| child_id | BIGINT FK children | không | | — |
| classroom_id | BIGINT FK classrooms | không | | — |
| valid_from | DATE | không | Tính cả ngày này | — |
| valid_to | DATE | có | Tính cả ngày này; NULL = đang học | — |
| reason | VARCHAR(300) | có | Chưa dùng (entity không ánh xạ): lý do xếp/chuyển lớp ghi ở `child_placements` (V89) | — |
| created_by | BIGINT FK user_accounts | có | Người xếp/chuyển lớp (V63); NULL ở dữ liệu cũ | — |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Xếp lớp mở enrollment mới; chuyển lớp đóng enrollment đang mở rồi mở enrollment mới. `uk_enrollments_child_open` (V63, partial unique `valid_to IS NULL`): mỗi trẻ tối đa 1 enrollment đang mở; chồng thời gian giữa các enrollment đã đóng vẫn do service kiểm.
Index: `child_id`, `classroom_id`, `uk_enrollments_child_open`.

## child_placements  (module: child, scope: CHILD)
Mục đích: lịch sử xếp / chuyển lớp của trẻ, chỉ thêm (CHD-10, G94-180/CHD-02): ghi khi tiếp nhận có lớp (form, Excel) và khi `POST /children/{id}/placement`; chuyển năm học không ghi. Lớp tại một ngày vẫn đọc từ `enrollments`. Migration: V89.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| child_id | BIGINT FK children | không | | — |
| from_classroom_id | BIGINT FK classrooms | có | Lớp cũ; NULL = xếp lần đầu (tiếp nhận có lớp, trẻ chờ xếp lớp) | CHD-10 |
| to_classroom_id | BIGINT FK classrooms | không | Lớp mới; CHECK khác lớp cũ | CHD-10 |
| placed_by | BIGINT FK user_accounts | không | Người xếp | — |
| reason | VARCHAR(300) | có | Lý do (bắt buộc khi chuyển lớp — kiểm ở service; NULL khi xếp lần đầu không ghi) | — |
| placed_at | TIMESTAMPTZ | không | Lúc xếp | — |
| effective_from | DATE | có | Ngày vào lớp mới, có thể sau hôm nay (lịch chuyển / lớp chưa bắt đầu). V186; dòng cũ điền ngày của `placed_at`; NULL (seed chèn sau V186) đọc như ngày của `placed_at` | G94-180/CHD-14 |
| cancelled_at, cancelled_by | TIMESTAMPTZ, BIGINT FK user_accounts | có | Lịch chưa tới ngày bị hủy (`DELETE /children/{id}/placement/scheduled`), bị thay bằng lịch khác hoặc trẻ nghỉ học trước ngày đó; dòng vẫn giữ | G94-180/CHD-14 |
Index: `idx_child_placements_child` (`child_id`, `placed_at DESC`).

## attendance_records  (module: attendance, scope: CLASS)
Mục đích: điểm danh và tham gia ăn của một trẻ trong một ngày (ATT-01, ATT-02). Migration: `V21__create_attendance.sql`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| child_id | BIGINT FK children | không | Trẻ; UNIQUE `(child_id, date)` — lưu lặp chỉ cập nhật | ATT-01b |
| classroom_id / campus_id | BIGINT FK | không | Lớp, điểm trường lúc ghi (scope) | AUTH-03 |
| date | DATE | không | Ngày điểm danh | — |
| status | VARCHAR(20) | không | `PRESENT` / `EXCUSED` / `UNEXCUSED` | — |
| meals | VARCHAR(40) | không | Bữa trẻ ăn, dạng `LUNCH,AFTERNOON`; vắng = rỗng; chỉ bữa của nhóm tuổi | ATT-02 |
| absent_part | VARCHAR(10) | có | `MORNING` / `AFTERNOON`: buổi nghỉ có phép theo đơn nửa buổi; `status` là của buổi còn lại (nghỉ sáng: `EXCUSED` = chưa đến, `PRESENT` = đã đến, `UNEXCUSED` = vắng cả ngày). Null = cả ngày (V149) | ATT-13 |
| recorded_by, recorded_at | BIGINT FK user_accounts, TIMESTAMPTZ | không | Lần ghi gần nhất | — |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Index: `(classroom_id, date)`.

## leave_requests  (module: attendance, scope: CHILD)

Mục đích: đơn nghỉ phụ huynh gửi qua App (ATT-04, ATT-05, ATT-05b), không duyệt. Migration: V49. Tạo đơn ghi `attendance_records` Vắng có phép, không suất cho các ngày học chưa qua giờ chốt (`recorded_by` = phụ huynh); hủy bỏ các bản ghi đó từ ngày chưa qua giờ chốt.

| Cột | Kiểu | Null | Ghi chú |
| --- | --- | --- | --- |
| child_id | BIGINT FK children | không | |
| from_date, to_date | DATE | không | CHECK `to_date >= from_date` |
| reason | VARCHAR(500) | không | |
| part | VARCHAR(10) | không | `FULL_DAY` (mặc định) / `MORNING` / `AFTERNOON`; nửa buổi CHECK `from_date = to_date` (V149, ATT-12) |
| eats | BOOLEAN | không | Bé ăn các bữa của buổi còn học (mặc định có; V149, ATT-12) |
| created_by | BIGINT FK user_accounts | không | Phụ huynh gửi |
| cancelled_from | DATE | có | Hủy từ ngày này; hiệu lực tới `cancelled_from - 1` |
| cancelled_by, cancelled_at | BIGINT FK, TIMESTAMPTZ | có | |
| teacher_seen_at | TIMESTAMPTZ | có | Lần đầu GV của lớp (dạy chính / dạy thay ngày của đơn) mở danh sách đơn hoặc màn điểm danh ngày của đơn; ghi một lần, không ghi đè, BGH mở không tính (V178, Cần chốt 24/11/2026) |
| teacher_seen_by | BIGINT FK user_accounts | có | GV mở đầu tiên (V178) |

## attendance_record_history  (module: attendance, scope: CLASS)
Mục đích: lịch sử ghi/sửa từng bản ghi điểm danh (chỉ thêm). Migration: V21.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| record_id | BIGINT FK attendance_records (ON DELETE CASCADE) | không | | — |
| action | VARCHAR(20) | không | `RECORDED` / `UPDATED` | — |
| status, meals | như `attendance_records` | không | Giá trị sau lần ghi | — |
| absent_part | như `attendance_records` | có | Buổi nghỉ theo đơn sau lần ghi (V149) | ATT-13 |
| user_id, at | BIGINT FK user_accounts, TIMESTAMPTZ | không | Ai ghi, lúc nào | — |
| unlock_id | BIGINT FK attendance_day_unlocks | có | Ghi trong lần mở lại ngày | ATT-06 |

## attendance_day_unlocks  (module: attendance, scope: CLASS)
Mục đích: mở lại điểm danh một lớp/ngày đã khóa (HT mọi lớp, PHT lớp điểm trường mình). Migration: V21.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| classroom_id / campus_id | BIGINT FK | không | Lớp được mở lại | AUTH-01, AUTH-02 |
| date | DATE | không | Ngày học được mở lại (từ đầu năm học tới hôm nay) | — |
| valid_until | TIMESTAMPTZ | không | Hạn mở lại: sau lúc mở, không quá hết ngày kết thúc năm học; thu hồi ⇒ = lúc thu hồi | ATT-06 |
| reason | VARCHAR(300) | không | Lý do | — |
| unlocked_by, unlocked_at | BIGINT FK user_accounts, TIMESTAMPTZ | không | | — |
| revoked_by, revoked_at | BIGINT FK user_accounts, TIMESTAMPTZ | có | Kết thúc sớm | — |
Mỗi lớp/ngày tối đa một lần mở còn hiệu lực (service kiểm). Index: `(classroom_id, date)`.

## pickup_records  (module: attendance, scope: CHILD)
Mục đích: mỗi lần GV xác minh người đón khi trả trẻ (PCK-02, PCK-04, ATT-10). Khớp ảnh phụ huynh hoặc phụ huynh xác nhận qua điện thoại thì trả; lần không trả được vẫn lưu. Không sửa, không hủy. Migration: V66.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| child_id, classroom_id, campus_id | BIGINT FK | không | Trẻ, lớp, điểm trường lúc trả | ATT-10 |
| date | DATE | không | Ngày (chỉ ghi cho hôm nay); trả thành công tối đa một lần/trẻ/ngày (UNIQUE có điều kiện) | PCK-04 |
| outcome | VARCHAR(20) | không | `HANDED_OVER` / `NOT_HANDED_OVER` (theo cách xác minh) | PCK-02 |
| verification | VARCHAR(20) | không | `PHOTO_MATCH` / `PHONE_CONFIRMED` / `PHONE_DECLINED` | PCK-02 |
| guardian_position | SMALLINT | có | Phụ huynh khớp ảnh (vị trí trên hồ sơ trẻ); có khi và chỉ khi `PHOTO_MATCH` | PCK-02 |
| pickup_person_name, pickup_person_relationship, pickup_person_phone | VARCHAR | không / có / không | Người đón chép từ hồ sơ lúc trả (khớp ảnh); gọi phụ huynh thì người đón ghi trong `note` | PCK-04 |
| handed_over_at | TIMESTAMPTZ | có | Giờ trả thực tế (GV nhập, không sau giờ hiện tại); có khi và chỉ khi đã trả | PCK-04 |
| note | VARCHAR(500) | không | Ghi chú; nội dung cuộc gọi (bắt buộc khi gọi phụ huynh) | PCK-02 |
| notified_parents | SMALLINT | không | Số tài khoản phụ huynh đã được báo trẻ được đón | PCK-04 |
| recorded_by, recorded_at | BIGINT FK user_accounts, TIMESTAMPTZ | không | GV ghi, lúc ghi | — |
Index: `uk_pickup_records_child_date_handed_over`, `(classroom_id, date)`, `(child_id, date)`.

## notifications  (module: notification, scope: USER)
Mục đích: thông báo theo người nhận để App/Web hiện danh sách; đồng thời là hàng chờ đẩy (outbox, spec 019) — worker đẩy tới thiết bị sau khi lưu. Migration: V66, V78, V104, V139, V153.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| user_id | BIGINT FK user_accounts | không | Người nhận | PAR-06 |
| type | VARCHAR(40) | không | `CHILD_PICKED_UP`, `MEAL_COUNT_RECONFIRM` (V79), `CHILD_WITHDRAWN`, `GUARDIAN_PHONE_CHANGE_REQUESTED`, `GUARDIAN_PHONE_CHANGE_DECIDED` (V87), `CHILD_TB_CONTACT`, `CHILD_TB_CONTACT_DATE_CHANGED`, `HEALTH_RESULT_PUBLISHED`, `HEALTH_RESULT_UPDATED`, `HEALTH_CHECK_OPENED` (V88), `CHILD_PLACED` (V89), `EDU_SUBMITTED`, `EDU_STEP_APPROVED`, `EDU_RELEASED`, `EDU_RETURNED`, `EDU_DEADLINE_EXTENDED`, `EDU_DEADLINE_NEAR` (V109), `ATTENDANCE_DAY_UNLOCKED` (V119); V121 đặt lại danh sách đủ; `WEEKLY_COMMENT_SENT` (V129, OBS-29); `ATTENDANCE_REMINDER`, `ASSESSMENT_REMINDER`, `ASSESSMENT_REOPENED`, `LEADER_REMINDER` (V133, OBS-30); `STAFF_ASSIGNED`, `CUTOFF_CHANGED`, `LEAVE_REQUEST_CHANGED`, `MEAL_COUNT_CONFIRMED`, `REWARD_LIST_UPDATED` (V134, OBS-31); `DAILY_HEALTH_NOTED`, `SCHOOL_YEAR_ACTIVATED` (V135, OBS-31 bổ sung 14/11); `HEALTH_TREND_APPROVED` (V138, HLT-21).; `SCHOOL_ANNOUNCEMENT` (V140), `MENU_PUBLISHED`, `LEAVE_REQUEST_CREATED`, `CHILD_EVALUATION_CONFIRMED`, `THEME_EVALUATION_CONFIRMED` (V141). CHECK `ck_notifications_type` liệt kê đủ — thêm loại phải tạo lại trong migration mới | PCK-04, NUT-03, G94-180/CHD-03, AUTH-21, G94-180/CHD-07, HLT-08, HLT-11, PAR-03, CHD-10, EDU-74, ATT-08, OBS-29, OBS-30, HLT-21 |
| title, body | VARCHAR(150), VARCHAR(500) | không | Nội dung hiển thị (có tên trẻ — không ghi log) | — |
| child_id | BIGINT FK children | có | Trẻ liên quan (App mở đúng màn hình) | — |
| link | VARCHAR(255) | có | V109: đường dẫn Web mở thẳng hồ sơ kế hoạch giáo dục; nhắc "Gần đến hạn" không tạo trùng cùng người + loại + link | EDU-74 |
| created_at | TIMESTAMPTZ | không | | — |
| read_at | TIMESTAMPTZ | có | Người nhận đã xem (chỉ cho badge của chính họ; trường không theo dõi — PAR-05) | PAR-05 |
| push_state | VARCHAR(10) | không | V130: `PENDING` (chờ đẩy/thử lại), `SENT`, `FAILED` (quá 60 phút hoặc lỗi vĩnh viễn), `SKIPPED` (không thiết bị; mọi dòng có trước V130) | PAR-05 |
| push_attempts | SMALLINT | không | V130: số lượt đã đẩy | — |
| push_next_at | TIMESTAMPTZ | có | V130: lần thử lại kế tiếp (lùi dần 1→30 phút) | — |
| announcement_id | BIGINT FK school_announcements | có | V131: thông báo của trường; duy nhất cùng `user_id` | PAR-05 |
Index: `(user_id, created_at DESC, id DESC)`; V109 `(user_id, type, link) WHERE link IS NOT NULL`; V130 `(id) WHERE push_state = 'PENDING'`.

## school_announcements  (module: announcement, scope: SCHOOL/CAMPUS)
Mục đích: thông báo của trường do BGH soạn (PAR-05, PAR-07, PAR-08). Migration: V131, V132 (FK lịch).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| sender_id | BIGINT FK user_accounts | không | HT/PHT gửi; lịch lặp = HT tạo lịch | PAR-07 |
| title, body | VARCHAR(150), VARCHAR(4000) | không | Nội dung | PAR-07 |
| scope_type | VARCHAR(10) | không | `SCHOOL`, `CAMPUS`, `AGE_GROUP`, `CLASSROOM` | PAR-07 |
| scope_campus_id, scope_age_group_id, scope_classroom_id | BIGINT FK | có | Theo phạm vi; lớp thì lưu cả điểm trường của lớp | PAR-07 |
| roles | VARCHAR(60) | không | `PARENT,TEACHER,KITCHEN,BGH` | PAR-07 |
| status | VARCHAR(10) | không | `SCHEDULED` → `SENDING` → `SENT`; `SCHEDULED` → `CANCELLED` | PAR-08 |
| send_at, sent_at | TIMESTAMPTZ | không / có | Giờ hẹn (≤ 30 ngày) / lúc gửi xong | PAR-08 |
| recipient_count | INT | không | Số người nhận (không theo dõi ai đã đọc) | PAR-05 |
| schedule_id | BIGINT FK announcement_schedules | có | Tạo từ lịch gửi lặp | PAR-10 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Index: `(send_at) WHERE status IN ('SCHEDULED','SENDING')`, `(created_at DESC, id DESC)`.

## announcement_attachments  (module: announcement)
Mục đích: tệp đính kèm thông báo của trường, tối đa 5, JPG/PNG/PDF ≤ 10 MB, lưu S3 riêng tư (`announcements/`). Migration: V131.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| announcement_id | BIGINT FK school_announcements ON DELETE CASCADE | không | | PAR-07 |
| file_key, file_name, content_type, size_bytes | | không | Khóa trên kho, tên gốc, loại, dung lượng | PAR-07 |
| created_at | TIMESTAMPTZ | không | | — |

## announcement_templates  (module: announcement)
Mục đích: mẫu soạn sẵn; `campus_id` null = mẫu toàn trường. Migration: V131.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| name, title, body | VARCHAR(100), VARCHAR(150), VARCHAR(4000) | không | | PAR-08 |
| campus_id | BIGINT FK campuses | có | Mẫu của điểm trường (PHT chỉ sửa mẫu điểm trường mình) | PAR-08 |
| created_by, created_at, updated_at | | không | | — |

## announcement_schedules  (module: announcement)
Mục đích: lịch gửi lặp một mẫu theo tuần/tháng, chỉ HT. Migration: V132.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| template_id | BIGINT FK announcement_templates | không | Mẫu đang dùng thì không xóa được | PAR-10 |
| scope_*, roles | như school_announcements | | Người nhận | PAR-07 |
| frequency | VARCHAR(10) | không | `WEEKLY` (day_of_week 1–7) / `MONTHLY` (day_of_month 1–31, tháng thiếu ngày ⇒ ngày cuối tháng) | PAR-10 |
| send_time | TIME | không | Giờ gửi (múi giờ trường) | PAR-10 |
| next_run_at | TIMESTAMPTZ | không | Lần chạy kế tiếp; ngày nghỉ bị bỏ khi tới lượt | PAR-10, SCH-05 |
| active | BOOLEAN | không | | — |
Index: `(next_run_at) WHERE active`.

## notification_rules  (module: notification)
Mục đích: phần HT đã chỉnh của quy tắc thông báo tự động; danh mục loại nằm trong code `NotificationRuleCatalog`. Migration: V132.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| type | VARCHAR(40) PK | không | Loại thông báo | PAR-09 |
| enabled | BOOLEAN | không | Loại bắt buộc luôn coi là bật | PAR-09 |
| title_template, body_template | VARCHAR(150), VARCHAR(500) | có | Câu chữ có biến `{ten}`; null = mặc định | PAR-09 |
| updated_by, updated_at | | không | | — |

## device_tokens  (module: notification, scope: USER)
Mục đích: thiết bị nhận thông báo đẩy; một token thuộc một người dùng, máy đăng nhập người khác thì chuyển; token bị FCM báo hỏng hoặc không cập nhật quá 270 ngày thì xóa. Migration: V66, V130.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| user_id | BIGINT FK user_accounts | không | | — |
| token | VARCHAR(512) | không | Token của dịch vụ đẩy; UNIQUE. Bí mật thiết bị — không ghi log | — |
| platform | VARCHAR(20) | không | `ANDROID` / `IOS` | — |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Index: `uk_device_tokens_token`, `(user_id)`, V130 `(updated_at)`.

## notification_email_deliveries  (module: notification, scope: USER)
Mục đích: hàng chờ email của thông báo kế hoạch giáo dục (`EDU_*`); tạo cùng giao dịch với thông báo, `EmailOutboxWorker` gửi sau commit. Migration: V158 (G94-386).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| notification_id | BIGINT FK notifications (cascade) | không | UNIQUE: mỗi thông báo (1 người nhận × 1 sự kiện) tối đa 1 email | EDU-74 |
| scope | VARCHAR(300) | có | Phạm vi hiện trong email: năm học · nhóm tuổi · lớp | EDU-74 |
| state | VARCHAR(10) | không | `PENDING` / `SENT` / `FAILED` / `SKIPPED` | — |
| attempts | INTEGER | không | Số lần gửi đã thử (≥0) | — |
| next_attempt_at, last_attempt_at, completed_at | TIMESTAMPTZ | có | Hẹn thử lại / lần thử cuối / lúc kết thúc; CHECK: PENDING ⇔ chưa kết thúc | — |
| last_error_kind | VARCHAR(32) | có | `NO_EMAIL`, `NO_NOTIFICATION`, `SEND_FAILED`, `INVALID_MESSAGE`; không lưu địa chỉ/nội dung | — |
| created_at | TIMESTAMPTZ | không | | — |
Index: `uq_notification_email_delivery`, `idx_notification_email_due (next_attempt_at, id) WHERE state = 'PENDING'`.

## daily_observations  (module: learning-observation, scope: CHILD)
Mục đích: đánh giá hằng ngày view Hoạt động chung + nhận xét chung của trẻ trong ngày. Migration: `V41__create_daily_observations.sql`. Dữ liệu quan sát — không log.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| child_id / classroom_id / campus_id | BIGINT FK | không | Trẻ, lớp, điểm trường lúc ghi; UNIQUE `(child_id, date)` | OBS-15, OBS-20 |
| date | DATE | không | Ngày đánh giá | OBS-18 |
| health_overridden / health_signs / health_note | BOOLEAN / VARCHAR(100) / VARCHAR(500) | không | GV sửa ô Sức khỏe; false ⇒ đọc từ sức khỏe trong ngày | OBS-16 |
| meals | JSONB | không | Bữa của lớp ⇒ `AN_HET` / `AN_IT` / `KHONG_AN` | OBS-15 |
| nap / emotion | VARCHAR(20) | có | `NGU_TOT`/`NGU_IT`/`KHONG_NGU`; `HAPPY`/`CALM`/`SAD`/`UPSET` | OBS-15 |
| participation | VARCHAR(20) | có | Tham gia cả ngày `TICH_CUC`/`BINH_THUONG`/`CHUA_TICH_CUC`; không phụ thuộc giáo án (tham gia theo hoạt động ở `daily_activity_results`) | OBS-15 |
| behaviors / behavior_note | VARCHAR(200) / VARCHAR(500) | không | Danh sách hành vi quan sát, ghi chú | OBS-15 |
| flag | BOOLEAN | có | 1 cờ / trẻ / ngày | OBS-15 |
| comment | VARCHAR(500) | không | Nhận xét chung (dùng chung 2 view) | OBS-15, OBS-17 |
| recorded_by/at, updated_by/at | BIGINT FK user_accounts, TIMESTAMPTZ | | | — |

## daily_activity_results  (module: learning-observation, scope: CHILD)
Mục đích: Kiến thức kỹ năng — kết quả theo MT cho mỗi hoạt động của giáo án tuần đã duyệt. Migration: V41.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| child_id / classroom_id / campus_id, date | BIGINT FK, DATE | không | UNIQUE `(child_id, date, activity_key)` | OBS-15 |
| activity_key | VARCHAR(40) | không | Khóa dòng hoạt động trong `edu_settings.week_rows` | EDU-19 |
| week_plan_id | BIGINT FK edu_week_plans | không | Kế hoạch tuần đã duyệt dùng khi chấm (V256 thay class_doc_id) | EDU-19 |
| participation | VARCHAR(20) | có | `TICH_CUC` / `BINH_THUONG` / `CHUA_TICH_CUC` | OBS-15 |
| goals_met / goals_effort / goals_not_met | VARCHAR(500) | không | id `edu_goal_rows` dạng `1,2`; một MT chỉ một kết quả; không tự ghi Đạt | OBS-17 |

## class_ratings  (module: learning-observation, scope: CLASS)
Mục đích: xếp loại nhóm lớp theo kỳ (sổ chỉ đạo chuyên môn mục 7). Migration: V69.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| classroom_id / campus_id / school_year_id | BIGINT FK | không | Lớp được chấm; UNIQUE `(classroom_id, period)` | OBS-24 |
| period | VARCHAR(12) | không | `SEMESTER_1` / `SEMESTER_2` / `YEAR` | OBS-24 |
| records, program, theme, environment, routine, health, parents | VARCHAR(10) | có | 7 tiêu chí: `TOT` / `KHA` / `DAT` / `CHUA_DAT` | OBS-24 |
| overall | VARCHAR(10) | có | Xếp loại chung do người chấm chọn | OBS-24 |
| note | VARCHAR(500) | có | Ghi chú | OBS-24 |
| rated_by / rated_at | BIGINT, TIMESTAMPTZ | không | Người chấm, thời điểm lưu gần nhất | OBS-24 |
| version | BIGINT | không | Khóa lạc quan: HT, PHT cùng sửa ⇒ người lưu sau nhận 409 | OBS-24 |

## assessment_day_unlocks  (module: learning-observation, scope: CLASS)

Mục đích: mở lại đánh giá một lớp/ngày đã khóa. Cột giống `attendance_day_unlocks`. Migration: V41. | OBS-19

## class_daily_comments (module: learning-observation, scope: CLASS)

Nhận xét chung lớp/ngày (OBS-22), migration mới `V42__create_class_daily_comments.sql`; không lưu vào nhận xét của trẻ và không tính là trẻ đã đánh giá.

| Cột | Kiểu | Null | Ý nghĩa |
| --- | --- | --- | --- |
| id | BIGINT | không | PK identity |
| classroom_id, campus_id | BIGINT | không | FK lớp/điểm trường, scope do BE suy từ lớp |
| date | DATE | không | Ngày học, unique cùng classroom_id |
| text | VARCHAR(500) | không | Nội dung quan sát; chuỗi rỗng nghĩa là đã xóa nội dung |
| recorded_by | BIGINT | không | FK user cập nhật gần nhất |
| updated_at | TIMESTAMPTZ | không | Thời điểm cập nhật do server ghi |

Ngày/khóa/mở lại theo OBS-18. Đọc tuần/tháng chỉ lấy nhận xét đúng lớp và ngày trong kỳ/năm; người ghi/timestamp trả về cùng nội dung, không log text.

## daily_health_entries  (module: attendance, scope: CHILD)
Mục đích: sức khỏe trong ngày — mỗi lần giáo viên lớp ghi nhận khi tiếp nhận trẻ đã lưu Có mặt (chỉ thêm, không sửa). Giáo viên quan sát, không chẩn đoán. Migration: `V22__create_daily_health_entries.sql`. Dữ liệu sức khỏe — không log.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| request_id | VARCHAR(64) | không | FE sinh mỗi lần bấm lưu; UNIQUE `(recorded_by, request_id)` — gửi lặp trả bản đã lưu | — |
| child_id / classroom_id / campus_id | BIGINT FK | không | Trẻ, lớp, điểm trường lúc ghi (scope) | AUTH-03 |
| date | DATE | không | Ngày ghi nhận (chỉ hôm nay) | — |
| temperature | NUMERIC(3,1) | có | Thân nhiệt đúng giá trị nhập; không tự đánh giá ngưỡng | — |
| observation | VARCHAR(20) | không | `NO_CONCERN` / `NOTED` | — |
| symptoms | VARCHAR(100) | không | Biểu hiện khi NOTED, dạng `COUGH,TIRED` | — |
| note | VARCHAR(500) | không | Ghi chú; NOTED cần biểu hiện hoặc ghi chú | — |
| actions | VARCHAR(100) | không | Xử trí khi NOTED (`MONITOR`, `MEDICAL_ROOM`, `PARENT_INFORMED`, `EARLY_PICKUP`, `REFERRAL`) | — |
| referral_place / referral_time / referral_escort | VARCHAR(150) / TIME / VARCHAR(100) | có | Bắt buộc nơi + giờ khi có `REFERRAL` | — |
| referral_escort_phone | VARCHAR(10) | có | SĐT di động người đi cùng, lưu dạng 10 số (V211) | Cá nhân |
| notification_status | VARCHAR(20) | không | `PENDING` (chưa có module thông báo phụ huynh) | — |
| recorded_by, recorded_at | BIGINT FK user_accounts, TIMESTAMPTZ | không | | — |
Index: `(child_id, date)`, `(classroom_id, date)`.

## health_check_campaigns  (module: health, scope: CAMPUS)
Mục đích: đợt khám sức khỏe (`EXAM`, bác sĩ khám, thường 1 lần/năm học) và kỳ cân đo (`MEASUREMENT`, giáo viên cân đo, khoảng 3 tháng/lần) của một điểm trường. Trạng thái (`UPCOMING`/`IN_PROGRESS`/`CLOSED`/`CANCELLED`) tính từ ngày và mốc đóng/hủy, không lưu. Đợt thuộc năm học của ngày bắt đầu (G94-180/HLT-08). Migration: `V64__create_health_checks.sql`, V67 (đóng tự động, HLT-17).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| kind | VARCHAR(20) | không | `EXAM` / `MEASUREMENT`; không đổi sau khi tạo | HLT-01, HLT-08 |
| campus_id | BIGINT FK campuses | không | Điểm trường (scope); không đổi sau khi tạo | AUTH-01, AUTH-02 |
| name | VARCHAR(150) | không | Tên đợt/kỳ | — |
| start_date, end_date | DATE | không | Khoảng ngày nhập kết quả; `end_date >= start_date` | HLT-01 |
| examiner | VARCHAR(150) | không | Đơn vị khám/bác sĩ; kỳ cân đo luôn rỗng (CHECK) | HLT-08 |
| note | VARCHAR(500) | không | Ghi chú | — |
| created_by, created_at, updated_at | BIGINT FK user_accounts, TIMESTAMPTZ | không | | — |
| closed_at, closed_by | TIMESTAMPTZ, BIGINT FK user_accounts | có | Đóng: khóa kết quả, trẻ chưa có kết quả (phiếu khám, số đo) thành vắng; `closed_by` null khi hệ thống tự đóng (`EXAM`, `MEASUREMENT` — HLT-17). Có người đóng thì phải có `closed_at` (V67) | HLT-17 |
| cancelled_at | TIMESTAMPTZ | có | Hủy (chỉ khi chưa có kết quả); không đồng thời đóng | — |
Index: UNIQUE `uk_health_check_campaigns_campus_open` (`campus_id`) WHERE chưa đóng, chưa hủy — mỗi điểm trường một đợt/kỳ chưa đóng, tính chung hai loại; `(campus_id, start_date)`.

## health_check_campaign_history  (module: health, scope: CAMPUS)
Mục đích: lịch sử thao tác của đợt/kỳ, chỉ thêm. Migration: V64, V67 (actor hệ thống).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| campaign_id | BIGINT FK health_check_campaigns | không | | — |
| action | VARCHAR(20) | không | `CREATED` / `UPDATED` / `CLOSED` / `REOPENED` / `CANCELLED` | — |
| user_id | BIGINT FK user_accounts | có | Người thao tác; null khi hệ thống tự đóng (`CLOSED`, hiển thị "Hệ thống", V67) | HLT-17 |
| reason | VARCHAR(300) | có | Lý do (bắt buộc khi mở lại) | — |
| created_at | TIMESTAMPTZ | không | | — |

## health_check_absences  (module: health, scope: CLASS)
Mục đích: trẻ chưa có kết quả khi đóng đợt/kỳ ("Vắng"), kèm lớp lúc đóng; mở lại thì xóa. Migration: V64.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| campaign_id, child_id | BIGINT FK | không | Khóa chính ghép | — |
| classroom_id | BIGINT FK classrooms | không | Lớp của trẻ lúc đóng | — |

## health_measurements  (module: health, scope: CHILD)
Mục đích: một lần đo của trẻ trong đợt/kỳ (HLT-13 lưu từng lần đo). Kỳ cân đo: số đo GV nhập; đợt khám: phiếu khám Phụ lục II (`exam`, HLT-08). Lưu/sửa là công bố cho phụ huynh (`published_at`, HLT-11); phiếu khám nháp chưa công bố, chưa tính là kết quả. Dữ liệu sức khỏe — không log. Migration: V64, V65, V187.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| child_id | BIGINT FK children | không | | — |
| campaign_id | BIGINT FK health_check_campaigns | không | Đợt/kỳ; UNIQUE `(child_id, campaign_id)` | HLT-01 |
| classroom_id | BIGINT FK classrooms | không | Lớp của trẻ tại ngày đo (scope, báo cáo theo lớp) | HLT-09 |
| date | DATE | không | Ngày đo do hệ thống ghi, không sửa (user chốt 2026-11-04): lần nhập đầu = hôm nay kẹp trong khoảng của đợt/kỳ (đợt/kỳ tự đóng sau ngày kết thúc — HLT-17 — nên thực tế là ngày nhập); phiếu khám = ngày lưu lần đầu. Trong khoảng của đợt/kỳ, không ở tương lai. Mỗi trẻ một ngày tối đa một số đo kỳ cân đo và một phiếu khám: UNIQUE `(child_id, date)` có điều kiện `exam_status IS NULL` / `IS NOT NULL` (V187, thay UNIQUE `(child_id, date)` của V64 — user chốt 2026-11-24) | HLT-01, HLT-08, HLT-13 |
| height_cm, weight_kg | NUMERIC(4,1) | có (chỉ phiếu khám nháp) | 40–150 cm, 3–60 kg (CHECK) | HLT-01 |
| head_circumference_cm | NUMERIC(3,1) | có | 30–60 cm; chỉ phiếu khám ghi, khi trẻ chưa quá 60 tháng tại ngày khám. Kỳ cân đo không ghi từ 2026-11-04 (null); số đo kỳ cân đo cũ có thể còn giá trị, sửa số đo giữ nguyên | HLT-01, HLT-08 |
| note | VARCHAR(500) | không | Ghi chú, không ghi chẩn đoán | — |
| measured_by | BIGINT FK user_accounts | không | GV nhập | HLT-09 |
| published_at | TIMESTAMPTZ | có (chỉ phiếu khám nháp) | Lúc công bố (lưu, kết luận, sửa) | HLT-11 |
| published_by | BIGINT FK user_accounts | có | Người công bố lần gần nhất (V65) | HLT-11 |
| exam | JSONB | có | Phiếu khám Phụ lục II đã chuẩn hóa: hành chính, tiền sử, sinh tồn, dinh dưỡng, phát triển, tiêm chủng, lâm sàng, kết luận (`HealthExamForm`); null với số đo của kỳ cân đo (V65) | HLT-08 |
| exam_status | VARCHAR(20) | có | `DRAFT` / `CONCLUDED`; có khi và chỉ khi có `exam` (V65) | HLT-08, HLT-11 |
| concluded_at | TIMESTAMPTZ | có | Lần kết luận đầu tiên; có khi và chỉ khi `CONCLUDED` (V65) | HLT-08 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Index: `(campaign_id, classroom_id)`; UNIQUE có điều kiện `uk_health_measurements_child_date_round (child_id, date) WHERE exam_status IS NULL` và `uk_health_measurements_child_date_exam (child_id, date) WHERE exam_status IS NOT NULL` (V187).

## health_measurement_edits  (module: health, scope: CHILD)
Mục đích: lịch sử sửa số đo, chỉ thêm (HLT-13). Migration: V64.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| measurement_id | BIGINT FK health_measurements | không | | — |
| user_id | BIGINT FK user_accounts | không | Người sửa | — |
| reason | VARCHAR(300) | không | Lý do sửa (bắt buộc) | HLT-13 |
| changes | JSONB | không | `[{ field, label, from, to }]` các ô đổi, chuỗi hiển thị (phiếu khám: số định danh che, chỉ 3 số cuối; bản ghi trước V65 không có `label`) | HLT-13 |
| created_at | TIMESTAMPTZ | không | | — |
Index: `(measurement_id, created_at)`.

## health_interpretations  (module: health, scope: CHILD)
Mục đích: giải thích xu hướng sức khỏe (HLT-02..05, AI-07): đoạn diễn giải do AI viết + cảnh báo xác định, nháp tới khi nhân sự duyệt; phụ huynh chỉ thấy bản `APPROVED` mới nhất (PAR-03). Không chứa tên, ngày sinh, mã trẻ ngoài `child_id`. Migration: V88, V137 (`content`), V138 (`period`).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| child_id | BIGINT FK children | không | | — |
| status | VARCHAR(20) | không | `DRAFT` / `APPROVED` (CHECK) | HLT-05, AI-02 |
| summary | TEXT | không | Bản văn: từ V137 ghép từ `content` (khối Tổng quan / Cần chú ý / Điểm tích cực / Gợi ý theo dõi / Lưu ý về dữ liệu); bản trước V137 là đoạn AI viết — không ngôn ngữ chẩn đoán | HLT-03, HLT-04, HLT-21 |
| content | JSONB | có | `{ overview, attentionPoints: [{ warningCode, text }], positives: [], followUps: [{ type, text }], limitations }`; mã cảnh báo, loại gợi ý do hệ thống cho phép; NULL ở bản trước V137 | HLT-21 |
| warnings | JSONB | không | `[{ code, level: "warning" hoặc "info", text }]` (`code` từ HLT-21, thiếu ở bản cũ) tính xác định từ số đo lúc phân tích | HLT-02 |
| period | VARCHAR(20) | không | Khoảng đã phân tích, cùng bộ lọc biểu đồ: `MONTHS_6` / `MONTHS_12` / `ALL` (CHECK `ck_health_interpretations_period`; bản trước V138 = `ALL`) | HLT-21 |
| measurement_ids | JSONB | không | Id các lần đo đã công bố trong khoảng `period` dùng để phân tích | HLT-02, HLT-21 |
| source | VARCHAR(10) | không | `AI` / `HUMAN` (người duyệt sửa câu chữ) (CHECK) | AI-01, AI-02 |
| model | VARCHAR(100) | có | Model AI đã dùng | AI-01 |
| generated_by, generated_at | BIGINT FK user_accounts, TIMESTAMPTZ | không | Người bấm phân tích, lúc tạo | AI-01 |
| approved_by, approved_at | BIGINT FK user_accounts, TIMESTAMPTZ | có | Có khi và chỉ khi `APPROVED` (CHECK `ck_health_interpretations_approval`) | HLT-05 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Index: `idx_health_interpretations_child` (`child_id`, `generated_at DESC`).

## health_follow_ups  (module: health, scope: CHILD) — ngừng dùng từ 2026-11-04
**Ngừng dùng** cùng bảng `health_follow_up_events`, `health_follow_up_images`: phiếu theo dõi đã bỏ (HLT-16 REMOVED, cảnh báo lưu ở sổ sức khỏe — HLT-19). Không còn entity/API ghi hay đọc; giữ dữ liệu cũ, xóa bảng bằng migration riêng khi team chốt. Ảnh cũ vẫn ở S3 dưới prefix `health/follow-up-results/`.
Mục đích (cũ): phiếu theo dõi sức khỏe, mở khi kết luận phiếu khám "theo dõi sát" (chuyển khám chuyên khoa, nguy cơ lao...). Trạng thái, vòng trao đổi, hạn tính khi đọc từ `health_follow_up_events`, không lưu. Migration: V65.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| child_id | BIGINT FK children | không | Mỗi trẻ tối đa một phiếu mở (UNIQUE có điều kiện `closed_at IS NULL`) | HLT-16 |
| campus_id | BIGINT FK campuses | không | Điểm trường của trẻ lúc mở (phạm vi BGH khi trẻ không còn lớp) | HLT-16 |
| opened_at, updated_at | TIMESTAMPTZ | không | | — |
| closed_at | TIMESTAMPTZ | có | Lúc đóng | HLT-16 |
| closed_by | BIGINT FK user_accounts | có | Người đóng; null khi hệ thống tự đóng (trẻ ra trường) | HLT-16 |
| close_reason | VARCHAR(300) | có | Lý do đóng; có khi và chỉ khi đã đóng | HLT-16 |
| close_outcome | VARCHAR(30) | có | `DOCTOR_NORMAL` / `KNOWN_CONDITION` / `NO_SPECIALIST_RESULT`; null khi tự đóng | HLT-10, HLT-16 |
| close_condition_text | VARCHAR(100) | có | Tên vấn đề đã biết; có khi và chỉ khi `KNOWN_CONDITION` | HLT-16 |
Index: `uk_health_follow_ups_child_open`, `(child_id, opened_at)`.

## health_follow_up_events  (module: health, scope: CHILD) — ngừng dùng từ 2026-11-04
Mục đích (cũ): dòng thời gian của phiếu theo dõi; thứ tự `id` là thứ tự thời gian. Migration: V65. Ngừng dùng: xem `health_follow_ups`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| follow_up_id | BIGINT FK health_follow_ups | không | | — |
| action | VARCHAR(30) | không | `OPENED` / `MEASUREMENT_ADDED` / `PARENT_CONTACTED` / `EXTERNAL_RESULT` / `CLOSED` | HLT-16 |
| user_id | BIGINT FK user_accounts | có | Người ghi; null khi hệ thống ghi | — |
| created_at | TIMESTAMPTZ | không | Lúc ghi; vòng trao đổi hạn 7 ngày từ lúc lưu kết quả mở vòng | HLT-16 |
| measurement_id | BIGINT FK health_measurements | có | Lần khám vào phiếu (mỗi lần khám tối đa một phiếu — UNIQUE có điều kiện), hoặc lần khám bác sĩ trao đổi tại buổi khám | HLT-16 |
| event_date | DATE | có | Ngày khám / ngày trao đổi / ngày khám chuyên khoa | HLT-16 |
| new_finding | BOOLEAN | có | Lần khám theo mẫu theo dõi có bất thường mới (mở vòng mới) | HLT-16 |
| at_exam | BOOLEAN | không | Trao đổi do bác sĩ với người đi cùng tại buổi khám | HLT-16 |
| note | VARCHAR(500) | có | Nội dung trao đổi / kết quả chuyên khoa / lý do đóng | HLT-16 |
| facility | VARCHAR(150) | có | Chuyên khoa, nơi khám | HLT-16 |
| next_visit_on | DATE | có | Ngày hẹn khám lại | HLT-16 |
| outcome, condition_text | VARCHAR | có | Kết quả đóng (sự kiện `CLOSED`) | HLT-16 |
| auto_reason | VARCHAR(30) | có | `CHILD_LEFT_SCHOOL` khi hệ thống tự đóng | HLT-16 |
Index: `(follow_up_id, id)`, `uk_health_follow_up_events_measurement`.

## health_follow_up_images  (module: health, scope: CHILD) — ngừng dùng từ 2026-11-04
Mục đích (cũ): ảnh kết quả khám chuyên khoa (tối đa 3 ảnh/lần ghi), tệp private ở S3 theo `storage_key` (prefix cũ `health/follow-up-results/`, biến `CARENEST_HEALTH_MEDIA_PREFIX` đã bỏ). Migration: V65. Ngừng dùng: xem `health_follow_ups`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| event_id | BIGINT FK health_follow_up_events | không | Sự kiện `EXTERNAL_RESULT` | HLT-16 |
| position | SMALLINT | không | 0–2; UNIQUE `(event_id, position)` | HLT-16 |
| storage_key | VARCHAR(36) | không | UUID object S3; UNIQUE | — |
| content_type | VARCHAR(30) | không | `image/jpeg` / `image/png` / `image/webp` (kiểm chữ ký tệp) | — |
| size_bytes | INTEGER | không | 1 B – 1 MB | — |
| created_at | TIMESTAMPTZ | không | | — |

## meal_counts  (module: nutrition, feature `meals`, scope: CAMPUS)
Mục đích: sổ báo ăn một bữa của một điểm trường trong ngày, tổng hợp từ điểm danh lúc qua giờ chốt (lần đầu mở sổ sau giờ chốt). Migration: `V26__create_meal_counts.sql`.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| campus_id / school_year_id | BIGINT FK | không | Điểm trường, năm học của sổ | AUTH-02 |
| date, session | DATE, VARCHAR(20) | không | Ngày, bữa (`MORNING`/`LUNCH`/`AFTERNOON`); UNIQUE `(campus_id, date, session)` | — |
| status | VARCHAR(30) | không | `PENDING_CONFIRMATION` / `CONFIRMED` | NUT-02 |
| needs_reconfirmation | BOOLEAN | không | Số đã đổi sau xác nhận, chờ PHT xác nhận lại; bếp vẫn dùng số cũ | NUT-03, ATT-07 |
| aggregated_at | TIMESTAMPTZ | không | Lúc tổng hợp | NUT-01 |
| confirmed_by, confirmed_at | BIGINT FK user_accounts, TIMESTAMPTZ | có | HT hoặc PHT điểm trường xác nhận lần gần nhất | NUT-02 |
| confirmed_by_role | VARCHAR(20) | có | Vai trò người xác nhận: `PRINCIPAL` / `VICE_PRINCIPAL` (V29) | NUT-02 |

## meal_count_lines  (module: nutrition, scope: CLASS)
Mục đích: số suất từng lớp của một bữa. `pending = true` là số mới chờ xác nhận lại; xác nhận ⇒ chép vào dòng `pending = false` rồi xóa dòng chờ. Migration: V26.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| meal_count_id | BIGINT FK meal_counts (ON DELETE CASCADE) | không | | — |
| classroom_id | BIGINT FK classrooms | không | UNIQUE `(meal_count_id, classroom_id, pending)` | — |
| present / absent / missing | INTEGER ≥ 0 | không | Sĩ số theo điểm danh lúc tổng hợp | — |
| normal / substitute | INTEGER ≥ 0 | không | Suất thường / suất thay thế (từ 25/11/2026 luôn ghi `substitute` = 0, mọi trẻ ăn nằm trong `normal`; dòng cũ có `substitute` > 0 gộp vào `normal` khi đọc; cột chưa xóa) | NUT-01, NUT-02 |

## meal_count_history  (module: nutrition, scope: CAMPUS)
Mục đích: lịch sử sổ báo ăn (chỉ thêm). Migration: V26.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| meal_count_id | BIGINT FK meal_counts (ON DELETE CASCADE) | không | | — |
| action | VARCHAR(30) | không | `AGGREGATED` / `CONFIRMED` / `ADJUSTED` / `ATTENDANCE_CHANGED` | NUT-03 |
| classroom_id | BIGINT FK | có | Lớp (điều chỉnh, điểm danh đổi) | — |
| delta_normal, delta_substitute | INTEGER | không | Chênh lệch số suất | — |
| note | VARCHAR(200) | có | Lý do (bắt buộc khi điều chỉnh) | NUT-03 |
| user_id, at | BIGINT FK user_accounts (có thể null: tự động), TIMESTAMPTZ | | | — |
## child_profiles  (module: child, scope: CHILD)
Mục đích: hành chính của trẻ, 1–1 với `children`; phiếu khám sức khỏe đọc từ đây; danh sách trẻ không trả phần này. Migration: V63. Dữ liệu nhạy cảm (CHD-05).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| child_id | BIGINT PK, FK children | không | | — |
| id_number | VARCHAR(20) | có | CCCD/mã định danh 12 số hoặc hộ chiếu 6–12 chữ và số (API kiểm định dạng) | CHD-05 |
| premature | VARCHAR(3) | không | `YES` / `NO` — sinh non | CHD-05 |
| gestation_weeks | SMALLINT | có | Tuần thai khi sinh 20–42 (CHECK). API tiếp nhận bắt buộc với mọi trẻ, khớp `premature` (YES ⇒ dưới 37, NO ⇒ từ 37) từ 2026-11-04; cột vẫn NULL được cho hồ sơ cũ, CHECK chỉ bắt khi `premature = YES` | CHD-05 |
| ethnicity, beneficiary | VARCHAR(100) | không | Dân tộc, đối tượng | CHD-05 |
| payment_source | VARCHAR(20) | không | Luôn `BHYT` (DEFAULT + CHECK), không nhập | CHD-05 |
| blood_type | VARCHAR(100) | có | Nhóm máu | CHD-05 |
| address_province, address_ward | VARCHAR(100) | không | Tỉnh/thành, phường/xã nơi ở | CHD-05 |
| address_street | VARCHAR(300) | không | Số nhà/thôn/xóm | CHD-05 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |

## child_guardians  (module: child, scope: CHILD)
Mục đích: phụ huynh trên hồ sơ trẻ, có trước khi có tài khoản (AUTH-20). Dòng có `user_id` = liên kết tài khoản phụ huynh–trẻ, là nguồn scope của phụ huynh (AUTH-04; bảng `guardian_child_links` cũ bị V122 gộp vào đây). Migration: V63, V81, V122.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| child_id | BIGINT FK children | không | | — |
| position | SMALLINT | không | Thứ tự nhập 0–2 ⇒ tối đa 3 phụ huynh mỗi trẻ (CHECK + UNIQUE cùng `child_id`) | AUTH-18 |
| full_name | VARCHAR(150) | không | | — |
| relationship | VARCHAR(30) | không | `FATHER` / `MOTHER` / `GRANDFATHER` / `GRANDMOTHER` / `SIBLING` / `GUARDIAN` (Bố, Mẹ, Ông, Bà, Anh/chị, Người giám hộ); `OTHER` còn trong CHECK cho dữ liệu cũ | AUTH-18 |
| phone | VARCHAR(10) | không | SĐT chuẩn hóa 10 số bắt đầu 0 (CHECK) = tên đăng nhập tài khoản phụ huynh | AUTH-18 |
| citizen_id | VARCHAR(12) | có (xem dưới) | CCCD 12 chữ số, khóa nhận diện phụ huynh | AUTH-18 |
| email | VARCHAR(255) | có | Email liên hệ, chữ thường | AUTH-18 |
| user_id | BIGINT FK user_accounts | có | Tài khoản đã liên kết với trẻ (nguồn scope phụ huynh); NULL = chưa kích hoạt hoặc đã gỡ liên kết | AUTH-04, AUTH-19, AUTH-20 |
| linked_at | TIMESTAMPTZ | có | V122. Lúc liên kết tài khoản với trẻ; có ⇔ `user_id` có (CHECK `ck_child_guardians_linked`) | AUTH-19 |
| photo_key, photo_content_type, photo_size_bytes, photo_updated_at | VARCHAR(255), VARCHAR(30), INTEGER, TIMESTAMPTZ | có (cùng có hoặc cùng null) | Ảnh chân dung tùy chọn khi tiếp nhận; private S3, JPG/PNG/WEBP ≤2 MiB; CHECK metadata hoàn chỉnh, V80. Ảnh ChildGuardian tách ảnh tài khoản và đọc theo id ổn định. | CHD-02, PCK-02 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Ràng buộc: UNIQUE (`child_id`, `position`), (`child_id`, `phone`), (`child_id`, `citizen_id`) dạng DEFERRABLE INITIALLY DEFERRED (Sửa hồ sơ đổi thông tin giữa hai phụ huynh trong một lần lưu); UNIQUE (`child_id`, `user_id`). `ck_child_guardians_citizen_id_required` **NOT VALID**: dòng thêm/sửa phải có CCCD; hồ sơ demo cũ có thể thiếu CCCD (nhập bổ sung).
`accountStatus` trả FE: `NOT_ACTIVATED` khi `user_id` NULL; có thì `user_accounts.status`.
Index: `idx_child_guardians_phone`, `idx_child_guardians_citizen_id`, `idx_child_guardians_user_id` (kiểm một người một tài khoản trên mọi hồ sơ — AUTH-18).

## child_health_declarations  (module: child, scope: CHILD)
Mục đích: khai báo sức khỏe khi tiếp nhận, 1–1 với trẻ; dị ứng có hiệu lực ngay cho bếp, điểm danh. Migration: V63. Dữ liệu sức khỏe nhạy cảm.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| child_id | BIGINT PK, FK children | không | | — |
| allergies_state, diet_state, other_notes_state | VARCHAR(20) | không | `REPORTED` (Có) / `NONE_REPORTED` (Không có) / `NOT_PROVIDED` (Chưa cung cấp); danh sách dị ứng ở `child_allergies` | CHD-06 |
| diet_text, other_notes_text | VARCHAR(500) | có | Có đúng khi mục là `REPORTED` (CHECK) | CHD-06 |
| self_history_state, family_history_state | VARCHAR(20) | không | Tiền sử bản thân, gia đình: chỉ `REPORTED` / `NONE_REPORTED` | HLT-06 |
| self_history_text, family_history_text | VARCHAR(300) | có | Tên bệnh; có đúng khi `REPORTED` | HLT-06 |
| tb_contact_state | VARCHAR(20) | không | Tiếp xúc người bệnh lao: `REPORTED` / `NONE_REPORTED` | CHD-07 |
| tb_contact_date | DATE | có | Ngày tiếp xúc gần nhất; có đúng khi `REPORTED` | CHD-07 |
| declared_by | BIGINT FK user_accounts | không | Người lưu gần nhất | — |
| declared_at | TIMESTAMPTZ | không | Lần lưu gần nhất | — |

## child_allergies  (module: child, scope: CHILD)
Mục đích: dị ứng của khai báo sức khỏe, thứ tự theo `id`; bếp và điểm danh đọc bảng này. Migration: V63.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| child_id | BIGINT FK child_health_declarations | không | | CHD-06 |
| name | VARCHAR(100) | không | Thực phẩm/chất gây dị ứng | CHD-06 |
Index: `idx_child_allergies_child_id`.

## child_health_declaration_history  (module: child, scope: CHILD)
Mục đích: lịch sử khai báo sức khỏe, chỉ thêm. Migration: V63.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| child_id | BIGINT FK children | không | | — |
| action | VARCHAR(30) | không | `DECLARED` / `UPDATED` / `UPDATED_FROM_FOLLOW_UP` (đóng phiếu theo dõi "vấn đề đã biết") / `UPDATED_FROM_EXAM` (kết luận phiếu khám, V65) | HLT-06, HLT-08, HLT-16 |
| user_id | BIGINT FK user_accounts | không | Người lưu | — |
| note | VARCHAR(500) | có | Lý do thay đổi | — |
| allergy_change, history_change | JSONB | có | `{ from, to }` khi dị ứng / tiền sử đổi | CHD-06, HLT-06 |
| created_at | TIMESTAMPTZ | không | | — |
Index: `idx_child_health_declaration_history_child_id` (`child_id`, `created_at`).

## child_history  (module: child, scope: CHILD)
Mục đích: lịch sử hồ sơ trẻ, chỉ thêm. Migration: V63.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| child_id | BIGINT FK children | không | | — |
| action | VARCHAR(20) | không | `ENROLLED` / `UPDATED` / `WITHDRAWN` / `READMITTED`; `LEAVE_SCHEDULED` (đặt lịch nghỉ học, note = lý do), `LEAVE_CANCELLED` (hủy lịch, note = "Lịch nghỉ học từ dd/MM/yyyy") (V189, `ck_child_history_action`); lúc job áp lịch ghi `WITHDRAWN` của người đặt lịch | CHD-03 |
| user_id | BIGINT FK user_accounts | không | Người làm | — |
| note | VARCHAR(500) | có | Lý do | CHD-03 |
| changes | JSONB | có | `[{ field, label, from, to }]` từng ô đổi khi Sửa hồ sơ (ghi từ 2026-11-10); số định danh của trẻ, CCCD phụ huynh chỉ 3 số cuối | CHD-05 |
| created_at | TIMESTAMPTZ | không | | — |
Index: `idx_child_history_child_id` (`child_id`, `created_at`).

## guardian_phone_change_requests  (module: identity-access, scope: ACCOUNT)
Mục đích: yêu cầu đổi SĐT của một phụ huynh trên hồ sơ trẻ (có tài khoản: SĐT = tên đăng nhập); gửi riêng bằng `POST /children/{id}/guardians/{guardianId}/phone-change-requests` (Sửa hồ sơ không đổi SĐT đã lưu — 2026-11-11). HT, hoặc PHT có quyền quản lý tài khoản phụ huynh ở điểm trường của trẻ, duyệt; người gửi có quyền thì tự duyệt được. Không lưu mật khẩu. Migration: V87, V91.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| user_id | BIGINT FK user_accounts | có | Tài khoản phụ huynh đổi SĐT; NULL = phụ huynh chưa có tài khoản (V91), duyệt chỉ đổi SĐT dòng phụ huynh, không SMS | AUTH-21 |
| child_id | BIGINT FK children | không | Hồ sơ trẻ nơi gửi (người duyệt theo điểm trường hiện tại của trẻ) | AUTH-21 |
| guardian_id | BIGINT FK child_guardians ON DELETE SET NULL | có | Dòng phụ huynh trên hồ sơ đó; NULL khi phụ huynh bị bỏ ở Sửa hồ sơ (V91; duyệt sau đó ⇒ 409) | — |
| old_phone, new_phone | VARCHAR(10) | không | SĐT lúc gửi (có tài khoản: tên đăng nhập), SĐT mới (khác nhau) | AUTH-21 |
| status | VARCHAR(20) | không | `PENDING` / `APPROVED` / `REJECTED` / `CANCELLED` (yêu cầu mới cùng phụ huynh/tài khoản thay thế) | AUTH-21 |
| reason | VARCHAR(300) | không | Lý do đổi số | — |
| requested_by, requested_at | BIGINT FK user_accounts, TIMESTAMPTZ | không | Người gửi (có quyền duyệt thì tự duyệt được), lúc gửi | AUTH-21 |
| decided_by, decided_at | BIGINT FK user_accounts, TIMESTAMPTZ | có | Có khi và chỉ khi `APPROVED`/`REJECTED` | AUTH-21 |
| decision_note | VARCHAR(300) | có | Ghi chú khi từ chối | — |
| sms_status | VARCHAR(10) | có | `SENT` / `FAILED` — SMS tên đăng nhập mới sau khi duyệt | L-15 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Index: `uq_phone_change_pending_user` (UNIQUE `user_id` khi `PENDING` — mỗi tài khoản tối đa một yêu cầu chờ), `uq_phone_change_pending_guardian` (UNIQUE `guardian_id` khi `PENDING`, V91), `child_id`, `status`.

## child_profile_change_requests  (module: identity-access, scope: CHILD)
Mục đích: yêu cầu sửa hồ sơ/khai báo sức khỏe trẻ do GV được cấp thêm CHILD_PROFILE_EDIT gửi; HT hoặc PHT điểm trường của trẻ duyệt mới ghi vào hồ sơ. Migration: V153.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| child_id | BIGINT FK children | không | Trẻ cần sửa (người duyệt theo điểm trường hiện tại của trẻ) | CHD-11 |
| kind | VARCHAR(30) | không | `PROFILE` / `HEALTH_DECLARATION` | CHD-11 |
| payload | JSONB | không | Nguyên body GV gửi (`UpdateChildRequest` hoặc `HealthDeclarationRequest`); áp khi duyệt | CHD-11 |
| status | VARCHAR(20) | không | `PENDING` / `APPROVED` / `REJECTED` / `CANCELLED` (yêu cầu mới cùng loại cùng trẻ thay thế) | CHD-11 |
| requested_by, requested_at | BIGINT FK user_accounts, TIMESTAMPTZ | không | GV gửi, lúc gửi | CHD-11 |
| decided_by, decided_at | BIGINT FK user_accounts, TIMESTAMPTZ | có | Có khi và chỉ khi `APPROVED`/`REJECTED` | CHD-11 |
| decision_note | VARCHAR(500) | có | Lý do từ chối (bắt buộc khi `REJECTED`) | CHD-11 |
| created_at, updated_at | TIMESTAMPTZ | không | | — |
Index: `uq_profile_change_pending` (UNIQUE `child_id, kind` khi `PENDING`), `status`, `requested_by`.

## Danh mục bán trú (module: nutrition, feature `meals`, scope: SCHOOL) — V54, V55, V83
Dùng chung hai điểm trường (SCH-06). Xóa = `status` `INACTIVE` (thực đơn, kho tham chiếu). Mọi bảng có `created_at`, `updated_at`; bảng sửa được có `created_by`, `updated_by` (FK `user_accounts`).

| Bảng | Cột chính | Ràng buộc | Rule ID |
| --- | --- | --- | --- |
| foods | code (UK), name, food_group, unit `g`/`ml`, purchase_unit, purchase_unit_size (>0), unit_price (giá theo đơn vị mua đang áp dụng, NUT-27), supplier_id FK suppliers (NCC đang áp dụng, null = chưa gán; V248 chuyển từ `food_prices` đã bỏ — đổi giá/NCC áp dụng ngay, lịch sử ở `audit_events` FOOD `PRICE_ADJUSTED` kèm lý do), kcal/protein/lipid/glucid trên 100 đơn vị, nutrient_source (bắt buộc), waste_pct [0,100), storage `FRESH`/`DRY`, origin `ANIMAL`/`PLANT` (V55), vi chất trên 100 đơn vị ăn được calcium, phosphorus, iron, zinc (mg), vitamin_a (µg), vitamin_b1, vitamin_b2, vitamin_pp, vitamin_c (mg) (V73, V172, NUMERIC(10,3), null = chưa có số liệu), chất dị ứng ở bảng nối `food_allergens` (V237), note, status | CHECK nhóm, đơn vị, không âm (cả vi chất khi có giá trị) | NUT-05, NUT-10, NUT-18, NUT-24, NUT-26 |
| food_allergens (V237) | food_id (CASCADE), allergen_code (một trong 9 mã enum `Allergen`: `SHRIMP`, `CRAB`, `FISH`, `EGG`, `COW_MILK`, `PEANUT`, `SOY`, `WHEAT`, `SESAME`) | PK (food, allergen_code); CHECK mã; thay chuỗi `foods.allergen_codes` (V83) | NUT-23, HLT-06 |
| dishes | code (UK), name, dish_type, description, reference (món tham khảo chỉ đọc), status | | NUT-18 |
| dish_ingredients | dish_id, food_id, age_group_id, grams_per_child (>0) | UK (dish, food, age_group) | NUT-18 |
| age_group_meal_configs | age_group_id, effective_from, meal_price, service_fee (V159, phí dịch vụ/trẻ/ngày trong giá suất, mặc định 0; ngân sách thực phẩm = meal_price − service_fee), kcal min–max, protein/lipid/glucid_pct min–max (cơ cấu P:L:G, % năng lượng), animal/plant_protein_g, animal/plant_lipid_g, glucid_g min–max (V58, gam/trẻ/ngày), morning/lunch/afternoon_kcal_pct min–max (V58, % nhu cầu năng lượng cả ngày của bữa), applied_protein_pct/applied_lipid_pct/applied_glucid_pct (V169, cơ cấu áp dụng P:L:G, % năng lượng 0–100, null = chưa chọn), daily_kcal_min/daily_kcal_max (V62 đổi tên, V205 thêm min; nhu cầu năng lượng cả ngày kcal/trẻ/ngày, > 0, min ≤ max; kcal_min/kcal_max là năng lượng khuyến nghị tại trường do hệ thống tính từ khoảng này, protein/lipid/glucid_pct_min/max là khoảng Thông tư nạp sẵn, NUT-33), calcium/phosphorus/iron/zinc/vitamin_a/vitamin_b1/vitamin_b2/vitamin_pp/vitamin_c `_min`/`_max` (V73, V172, mg hoặc µg/trẻ/ngày trên các bữa trường phục vụ, max null = chỉ cần đạt min) — null = chưa chốt, norm_basis. V58 đổi animal_protein_pct/animal_lipid_pct (V55) sang gam rồi bỏ; V198: budget_tolerance_pct (biên % quanh ngân sách thực phẩm để đạt tiền khi cân đối, 0–100, mặc định 5); V225: morning_price/lunch_price/afternoon_price (giá suất theo bữa, null = không nhập; có ít nhất một giá thì meal_price = tổng các giá đã nhập) | UK (age_group, effective_from); 0 ≤ service_fee ≤ meal_price; giá theo bữa ≥ 0; min ≤ max (cả vi chất); vi chất ≥ 0; daily_kcal_need > 0 | NUT-17, NUT-19, NUT-24, NUT-25, NUT-26, NUT-28, NUT-38 |
| suppliers | name, phone, address, id_card (dữ liệu cá nhân), delivery_person, status, contract_no, contract_start, contract_end (V155, hợp đồng hiện hành; gia hạn = sửa ngày) | CHECK start ≤ end | NUT-12, NUT-27 |

Bữa trong ngày theo nhóm tuổi vẫn ở `age_groups.meal_sessions` (V16), không lặp ở `age_group_meal_configs`.

## Kho khô (module: nutrition, feature `meals`, scope: CAMPUS) — V56, V83, V182, V234
Kho khô từng điểm trường theo lô (NUT-11). Tồn lô = Σ `stock_movements.quantity` của lô; bút toán không sửa, không xóa. Số lượng theo đơn vị gốc của thực phẩm (g/ml), giá theo đơn vị mua (như `foods.unit_price`).

| Bảng | Cột chính | Ràng buộc | Rule ID |
| --- | --- | --- | --- |
| stock_receipts | campus_id, supplier_id, received_date, status `DRAFT`/`CONFIRMED`/`CANCELLED`, note, confirmed_by/at, cancelled_by/at, cancel_reason; V156: forecast_id (FK `fresh_forecasts`, `ON DELETE SET NULL`), from_intake (phiếu sinh từ kiểm nhận hàng khô trong ngày), rejected_lines (jsonb `[{foodId, lotNo, expiryDate, quantity, note}]`: dòng không đạt, không thành lô) | Nháp sửa/xóa được; hủy chỉ khi lô chưa bị trừ; phiếu kiểm nhận lập thẳng `CONFIRMED` | NUT-11 |
| stock_receipt_lines | receipt_id (CASCADE), food_id (chỉ `DRY` — kiểm ở service), lot_no, expiry_date (≥ ngày nhận — service), quantity > 0, unit_price ≥ 0 | Phiếu đã xác nhận ⇒ mỗi dòng là một **lô** (V83 bỏ bảng `stock_lots`); index FIFO (food, expiry, id) | NUT-10, NUT-11 |
| stock_movements | lot_id (FK `stock_receipt_lines` = lô), campus_id, food_id, movement_type `RECEIPT`/`DEDUCT`/`ADJUST`/`SHORTFALL_DEDUCT`/`RECEIPT_CANCEL`/`SUPPLIER_RETURN`/`WRITE_OFF` (V182), quantity ≠ 0 (dương vào, âm ra), meal_date (ngày ăn của bút toán trừ), receipt_id, disposal_id (FK `stock_disposals`, V249 thay `return_id`/`write_off_id` của V234), reason, created_by (null = hệ thống) | `disposal_id` có giá trị ⇔ loại `SUPPLIER_RETURN` hoặc `WRITE_OFF` | NUT-11, NUT-29, NUT-30, P-38 |
| stock_disposals (V249) | code (unique, `XT-` trả NCC / `XH-` xuất hủy + `<yyyymmdd>-<điểm trường>-<nn>`), campus_id, kind `SUPPLIER_RETURN`/`WRITE_OFF`, supplier_id (FK `suppliers`, chỉ phiếu trả NCC), disposal_date, reason (≤ 500), created_by, created_at | Phiếu xuất kho khô; `supplier_id` có giá trị ⇔ trả NCC; V249 gộp `supplier_returns` + `stock_write_offs` (V234) vào bảng này; chỉ thêm, không sửa; số lượng ở `stock_movements.disposal_id` | NUT-29, NUT-30 |

## Kế hoạch tuần và nhu cầu kho (module: nutrition, feature `meals`) — V57, V83
| Bảng | Cột chính | Ràng buộc | Rule ID |
| --- | --- | --- | --- |
| meal_plans (V250, đổi tên từ `meal_plan_weeks`) | kind `WEEK`/`TEMPLATE`; tuần: week_start (thứ Hai, UK), status `DRAFT`/`PUBLISHED`, published_by/at, ngày của tuần ghép từ `meal_plan_items` (thứ 2–6), ngày không có món = ngày nghỉ (V246), day_notes jsonb `{ngày: lý do}` chỉ cho ngày nghỉ thêm (V252, ≤200 ký tự); mẫu: name (≤100), season_label (≤50), menu_block `NURSERY`/`KINDERGARTEN`, status `ACTIVE`/`INACTIVE`, week_start NULL | Tuần: công bố cả tuần một lần cho cả trường, đã công bố chỉ sửa ngoại lệ từng ngày (P-39). Mẫu: ngừng dùng, không xóa. Ràng buộc kiểm cột theo kind; V250 gộp `menu_template_sets` vào bảng này | NUT-08, NUT-13 |
| ~~meal_plan_days~~ (V236, **drop ở V246**) | — | Ngày nghỉ = ngày trùng lịch nghỉ năm học (`school_holidays`, không được xếp món) hoặc ngày người lập thực đơn chọn nghỉ (bỏ hết món); bỏ ghi chú theo ngày | NUT-08 |
| meal_plan_items | week_id (FK `meal_plans`, CASCADE), món của tuần: menu_date + menu_block `NURSERY`/`KINDERGARTEN`; món của mẫu: week_no 1–4 + weekday 1–5 (V250); session `MORNING`/`LUNCH`/`AFTERNOON`, dish_id, sort_order | UK (week, date, session, block, dish) cho tuần, UK (week, week_no, weekday, session, dish) cho mẫu; `ck_meal_plan_items_slot`: có ngày ⇔ không có tuần/thứ mẫu; khối suy từ `age_groups.age_to_months` ≤ 36; mẫu ngày = chỉ tuần 1 thứ 1, mẫu tuần = tuần 1, mẫu tháng = 4 tuần | NUT-13, NUT-18 |
| meal_plan_day_revisions | week_id, menu_date, before_note/before_items, after_note/after_items (jsonb `[{session, block, dishId, dishName}]`), reason (≥10 ký tự), issues (jsonb cảnh báo cân đối lúc sửa), changed_by, changed_at (V145) | Chỉ thêm, không sửa/xóa; mỗi lần sửa ngoại lệ một ngày đã công bố | NUT-08, P-39 |
| stock_daily_demands | campus_id, meal_date, food_id, required_qty (nhu cầu theo suất đã chốt), shortfall_qty (phần thiếu chưa trừ) | UK (campus, date, food); 0 ≤ shortfall ≤ required | NUT-07, NUT-11, P-38 |
| menu_ai_drafts (V160, V161 `edited_cells` = số ô người duyệt sửa lúc dùng; **drop ở V206**) | kind `MENU_WEEKLY`/`MENU_DAILY`/`MENU_DAY_FIX`, menu_block, week_start, target_date/session, from_dish_id, status `PENDING_REVIEW`/`APPLIED`/`DISMISSED`/`NO_FEASIBLE`, source `AI`/`RULE_BASED`, fallback_reason, provider, model, prompt_version, repair_rounds, latency_ms, request_json (mùa, mong muốn), output_json (ngày → ô → dish_id, lý do đã làm sạch), score_json, issues_json, input_fingerprint (SHA-256), created_by/at, decided_by/at, version | `NO_FEASIBLE` ⇔ source null; `PENDING_REVIEW` mà issues_json còn `BLOCKING` = phương án theo quy tắc chưa đạt định mức (response `feasible=false`); source `AI` ⇒ không fallback_reason; tuần/thay món cần week_start thứ Hai; không FK tới trẻ; không lưu prompt/response thô; không xóa (đo giá trị AI) | AI-01, AI-05, AI-07, NUT-08 |
| dish_embeddings (V162, cần extension `vector`; **drop ở V206**) | dish_id (PK, FK `dishes` ON DELETE CASCADE), model, content_hash (SHA-256 văn bản embed: tên, loại, thực phẩm chính, nhãn mùa), embedding (`vector` không cố định số chiều), updated_at | Một dòng mỗi món; vector chỉ xếp lại thứ tự món ứng viên theo mong muốn của PHT sau lọc cứng; model hoặc content_hash lệch ⇒ embed lại lười ở lần gợi ý kế tiếp; không index ANN (danh mục vài trăm món); không chứa dữ liệu trẻ; thiếu vector không chặn gợi ý | AI-03, AI-04, AI-06 |
| edu_rag_chunks (V194, cần extension `vector`) | id (PK, vd `MT-…`, `WEB-5527`), chunk_type (mt/activity/lesson), source (SEED/ISSUED/WEB), source_ref, content (chữ dùng để embed), meta (jsonb: age, theme, subject, url, fullText…), status (ACTIVE/HIDDEN), model, content_hash (SHA-256 của content), embedding (`vector`), created_at, updated_at | Kho mẩu tham khảo cho RAG soạn kế hoạch giáo dục (bước a: nạp kho + tìm thử). Nạp lúc khởi động từ `edu/rag/chunks.jsonl` (SEED, 862 mẩu) và `edu/rag/web_chunks.jsonl` (WEB, 150 giáo án web đã bỏ tên người/trường/địa danh); embed lười theo lô 50 khi model hoặc hash lệch; không index ANN (~1.000 dòng); không chứa dữ liệu trẻ; AI tắt ⇒ tìm từ khóa | AI-03, AI-04, AI-06 |

## Hàng tươi: bản dự trù và kiểm nhận (module: nutrition, feature `meals`, scope: CAMPUS) — V60, V61, V83, V238, V239, V245
Hàng tươi (`foods.storage = FRESH`) không vào kho (NUT-12): chỉ có bản dự trù theo kỳ và kiểm nhận 2 lần/ngày. Số lượng theo đơn vị gốc (g/ml), đã cộng thải bỏ. Bảng con dùng khóa thay thế `id` + khóa duy nhất theo khóa nghiệp vụ.

| Bảng | Cột chính | Ràng buộc | Rule ID |
| --- | --- | --- | --- |
| fresh_forecasts | campus_id, period_from, period_to, note, created_by, created_at, updated_at; sĩ số theo nhóm tuổi không lưu (V247 bỏ `fresh_forecast_counts`): tính khi đọc từ bản cân đối lần 1 của kỳ | CHECK from ≤ to và ≤ 31 ngày; lưu xong không sửa (đổi = lập bản mới), xóa được | NUT-07 |
| ~~fresh_forecast_dry_orders~~ (V238, **drop ở V245**) | — | Gộp vào `fresh_forecast_lines` (dòng `menu_date` NULL) | NUT-12 |
| fresh_forecast_lines | forecast_id (CASCADE), menu_date, food_id, quantity. `menu_date` có giá trị = lượng hàng tươi một ngày (do service tính); `menu_date` NULL = hàng khô đặt cho cả kỳ, chụp lúc lưu (V245) | UK (forecast, date, food); UK (forecast, food) WHERE menu_date NULL; quantity ≥ 0, dòng hàng khô > 0 | NUT-07, NUT-10, NUT-12 |
| day_balances | V199: balance_date, round 1\|2, rounding_step (null = chưa làm tròn), row_version, saved_by, saved_at | UK (date, round); round ∈ {1, 2}; step > 0 | NUT-31 |
| day_balance_counts | day_balance_id (CASCADE), campus_id, age_group_id, children | PK (balance, campus, age group); children ≥ 0 | NUT-31 |
| day_balance_lines | day_balance_id (CASCADE), age_group_id, session, dish_id, food_id, base_grams (trước làm tròn), grams, waste_pct, unit_price, purchase_unit, purchase_unit_size (chụp lúc lưu) | PK (balance, age group, session, dish, food); gam ≥ 0 | NUT-31, NUT-27 |
| fresh_checks | campus_id, check_date, round 1\|2, forecast_id (null ở lần 2; `ON DELETE SET NULL` — xóa bản dự trù giữ lịch sử), checked_by, checked_at, note | UK (campus, date, round) | NUT-12 |
| fresh_check_lines | check_id (CASCADE), food_id, supplier_id (V155, NCC theo dòng; backfill từ `fresh_checks.supplier_id`), expected_qty (chụp lúc ghi), received_qty (không bắt buộc), result `ENOUGH`/`SHORT`/`OVER`, note; V200: handling_action `ORDER_MORE`/`RETURN`/`KEEP`, handling_qty (cách xử lý chênh lệch ở kiểm nhận lần 2 theo cân đối, đơn vị gốc) | UK (check, food) | NUT-12, NUT-27 |
| food_samples | campus_id, sample_date, session, sampled_at, recorded_by, status `RECORDED`/`APPROVED`, approved_by/at, disposed_at, disposal_recorded_by, disposal_status `NONE`/`RECORDED`/`APPROVED`, disposal_approved_by/at, note, created_at, updated_at; món của mẫu ở `food_sample_dishes` (V239) | CHECK `disposal_status = NONE` ⇔ `disposed_at` null; không UK (một bữa có thể lưu nhiều lần); hủy ≥ 24 giờ sau `sampled_at` do service kiểm | NUT-21 |
| food_sample_dishes (V239) | sample_id (CASCADE), dish_id, weight (≤ 50), container (≤ 100), temperature (≤ 50) — ghi chú Mẫu 5, rỗng khi chưa ghi | PK (sample, dish); thay `food_samples.dish_ids` (bigint[]) và `dish_details` (jsonb) | NUT-21 |
| meal_photos | campus_id, photo_date, session, storage_key (key tệp trong kho S3: UUID cũ hoặc `meals/meal_...`, VARCHAR(255) từ V123), content_type, size_bytes, uploaded_by, uploaded_at | UK (campus, date, session) — đăng lại thì thay dòng và tệp; size > 0 | NUT-16 |

## auth_tokens (module: identity-access, scope: ACCOUNT/SYSTEM) — V231
Gộp 4 bảng khóa bảo mật sống ngắn (V231 chép dữ liệu rồi xóa `password_tokens` (V4 `web_auth_challenges`, V6 đổi tên), `parent_activation_codes` (V129), `otp_send_limits` (V4 `web_auth_rate_limits`), `revoked_web_sessions` (V143, V196)). Không FK nào trỏ vào; không lưu mã/OTP/email/token gốc.
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| token_key | VARCHAR(64) PK | không | `PASSWORD`: hash token; `ACTIVATION`: id tài khoản dạng chữ (mỗi tài khoản một dòng, gửi lại thay mã cũ); `OTP_LIMIT`: HMAC loại quota + lookup + cửa sổ; `REVOKED_SESSION`: claim `sid` Keycloak | AUTH-07, AUTH-18, AUTH-28 |
| kind | VARCHAR(20) | không | `PASSWORD`/`ACTIVATION`/`OTP_LIMIT`/`REVOKED_SESSION` | — |
| purpose | VARCHAR(20) | có | `PASSWORD`: `OTP`/`FIRST_LOGIN`/`RESET`; `REVOKED_SESSION`: `REPLACED` (401 1016) / `ENDED` (đăng xuất, 401 1002) | AUTH-07, AUTH-28 |
| user_id | BIGINT FK user_accounts, `ON DELETE CASCADE` | có | Tài khoản (null ở OTP decoy và bộ đếm) | AUTH-07, AUTH-18 |
| keycloak_user_id | VARCHAR(36) | có | Subject Keycloak (token mật khẩu, phiên thu hồi) | AUTH-28 |
| lookup_hash | VARCHAR(64) | có | HMAC tra cứu (OTP), dùng tính bucket khi gửi lại | AUTH-07 |
| provider_cipher | TEXT | có | Capability provider mã hóa (FIRST_LOGIN/RESET) | AUTH-07 |
| secret_hash | VARCHAR(64) | có | `otp_hmac` của OTP; SHA-256 hex `userId:mã` của mã kích hoạt | AUTH-07, AUTH-18 |
| attempts | INTEGER | không | Lần nhập sai 0–5 (token mật khẩu, mã kích hoạt: 5 ⇒ mã hủy); số lần đã gửi (bộ đếm OTP, ≥ 0) | AUTH-07, AUTH-18 |
| created_at | TIMESTAMPTZ | không | Lúc tạo; lúc thu hồi (phiên) | — |
| sent_at | TIMESTAMPTZ | có | Lần cấp mã kích hoạt gần nhất; gửi lại cách 60 giây | AUTH-18 |
| expires_at | TIMESTAMPTZ | không | Hạn dùng (OTP 5 phút, mã kích hoạt 72 giờ, phiên thu hồi 10 phút > tuổi access token); job dọn theo hạn | AUTH-18, AUTH-28 |
| resend_available_at | TIMESTAMPTZ | có | Lần gửi lại OTP sớm nhất | AUTH-07 |
| consumed_at | TIMESTAMPTZ | có | Token đã dùng; mã kích hoạt đã kích hoạt (khác NULL ⇒ không gửi lại) | AUTH-07, AUTH-18 |
| processing_owner | VARCHAR(43) | có | Khóa xử lý token mật khẩu | AUTH-07 |
Ràng buộc: `ck_auth_tokens_kind`; `ck_auth_tokens_attempts` (≥ 0, ≤ 5 trừ `OTP_LIMIT`); `ck_auth_tokens_password` (`expires_at > created_at`; OTP cần secret_hash + lookup_hash, không provider_cipher; FIRST_LOGIN/RESET cần user, keycloak user, provider_cipher, không secret_hash); `ck_auth_tokens_activation` (`token_key = user_id::text`, có secret_hash, sent_at, `expires_at > sent_at`); `ck_auth_tokens_otp_limit`; `ck_auth_tokens_revoked_session` (có keycloak user, lý do hợp lệ, `expires_at > created_at`). Index `idx_auth_tokens_user`, `idx_auth_tokens_kind_expiry`. Bộ đếm OTP dùng upsert PostgreSQL nguyên tử theo `token_key`, không vượt budget. Bảng `web_auth_sessions` (V4) đã xóa ở V5 theo ADR-0015.

## Kế hoạch giáo dục năm học và tổ  (module: education-plan, scope: SCHOOL theo nhóm tuổi)
Migration: `V11__create_edu_year_plans.sql`, `V12__relax_edu_theme_draft_constraints.sql`, `V23__drop_unused_edu_plan_tables.sql`, `V24__add_edu_year_plan_editing_lock.sql`, `V27__create_edu_settings.sql`, `V28__create_edu_class_docs.sql`, `V30__add_edu_year_plan_edit_sessions.sql`, `V31__add_edu_learning_resources.sql`, `V32__add_edu_plan_versions.sql`, `V41__edu_class_doc_sign_chain.sql`, `V80__expand_edu_workflow_policy.sql`, `V81__contract_edu_workflow_policy.sql` (EDU-54), `V89__separate_team_plans.sql` (expand), `V90__cutover_separate_education_plans.sql` (candidate contract spec015), `V95__create_edu_class_doc_releases.sql` (EDU-73), `V96__edu_semester_packages_and_day_plans.sql` (EDU-74), `V99__edu_drop_class_doc_adjustments.sql` (spec 005 DB-F), `V126__edu_resource_library.sql`, `V127__edu_resource_order_and_notices.sql` (spec 900 kho học liệu), `V128__edu_resource_personal_library.sql` (spec 901 kho cá nhân; xóa `edu_learning_resources`), `V253__fixed_edu_duration.sql` (EDU-56 sửa 07/12/2026: bỏ `edu_settings.duration_policy`/`duration_revision` và `duration_policy_snapshot` ở kế hoạch năm/tổ, `edu_class_docs`; số tuần cố định trong enum `EduDuration`).

Schema bên dưới là đích sau V97; chỉ kiểm trên scratch, chưa áp dụng DB đang dùng. App mới và V97 phải cutover đồng bộ; V96 vẫn để app cũ là writer duy nhất. Hai header dùng chung `edu_plan_id_seq` (allocationSize=1, không OWNED BY một bảng), giữ ID cũ, không lưu `plan_level`. `EduPlan` là mapped superclass, không phải bảng chung.

| Bảng | Cột chính | Ràng buộc | Rule ID |
| --- | --- | --- | --- |
| edu_year_plans | code VARCHAR(30), school_year_id, age_group_id, title VARCHAR(150) (rỗng được khi soạn), description VARCHAR(500), status, created_by (V255: đổi tên từ owner_id; bỏ owner_title, sent_by/sent_at, issued_by/issued_at, published_by — người gửi lấy từ sự kiện SUBMIT, người ban hành từ approvals, ngày ban hành = completed_at), editing_by/editing_since/editing_at/editing_from, edit_session_id UUID, content_revision BIGINT DEFAULT 0, last_save_request_id UUID, created_request_id UUID, version_no INTEGER DEFAULT 1 (V32), source_plan_id (V32, phiên bản được chép), review_round INT DEFAULT 0 (V87), approvals JSONB (V87), completed_at TIMESTAMPTZ (V87), print_snapshot JSONB (V87), last_author_id FK user_accounts (V254: người soạn cuối, chỉ đổi khi lưu nội dung; EDU-54/EDU-21), applied_policy_revision BIGINT, completion_policy JSONB, created_at, updated_at | UNIQUE code; UNIQUE (school_year_id, age_group_id, version_no) và UNIQUE partial (school_year_id, age_group_id) WHERE status <> 'APPROVED' (V32 thay UNIQUE cũ); CHECK version_no ≥ 1, (version_no = 1) ⇔ source_plan_id NULL; UNIQUE (created_by, created_request_id); status ∈ DRAFT/REVIEW/APPROVED (V88 siết 3 trạng thái; V87 nới REVIEW; V88 contract bỏ legacy EDITING/PENDING_VP/REJECTED); phiên đủ trường hoặc rỗng hoàn toàn; editing_from = 'DRAFT' (V88); FK user_accounts | EDU-01..05, EDU-10/22/23/25, EDU-54 |
| edu_team_plans | Các cột chung/workflow/lease/revision/request/timestamps như edu_year_plans; curriculum_source_plan_id BIGINT nullable, previous_source_plan_id BIGINT nullable, legacy_team_without_source BOOLEAN| Self-FK source_plan_id tới tổ; curriculum_source_plan_id/previous_source_plan_id FK năm. Legacy không nguồn giữ NULL + cờ true; bản có nguồn giữ FK + cờ false. UNIQUE (created_by,created_request_id); code, (school_year_id,age_group_id,version_no) và tối đa một bản chưa APPROVED cùng năm/tuổi chỉ tính dòng disabled = false (V212, EDU-116). Không cấp quyền xóa tổ từ cascade FK | EDU-01/54/55/57/62 |
| edu_team_review_items | team_plan_id FK, source_plan_id FK năm, item_kind (CONTENT/THEME/GOAL), item_id, reason (SOURCE_CHANGED/SOURCE_REMOVED/REF_LOST), resolved, resolved_at, resolved_by FK user | UNIQUE (team_plan_id,source_plan_id,item_kind,item_id); resolved có đủ người/thời điểm, unresolved cả hai NULL; item_id là tham chiếu đa hình được service kiểm, không FK giả | EDU-62 |
| edu_plan_sub_domains | school_year_plan_id / team_plan_id, domain_id, sort_order, text, lineage_id | V35: lĩnh vực con; FK plan CASCADE; ID/sequence chung ba bảng | EDU-09 |
| edu_plan_expected_results | school_year_plan_id / team_plan_id, domain_id, sort_order, text, lineage_id, sub_domain_id, sub_domain_key | V35: nhóm KQMĐ; sub tùy chọn; FK ghép cùng plan/domain; key = COALESCE(sub_domain_id,0) | EDU-09 |
| edu_plan_goals | school_year_plan_id / team_plan_id, domain_id, sort_order, text, lineage_id, goal_no, display_label, sub_domain_id, expected_result_id, sub_domain_key, curriculum_goal_id | V35: MT; cha tùy chọn; goal_no NOT NULL; FK ghép kiểm plan/domain/sub kể cả NULL; FK cha CASCADE, deferred. V93: display_label VARCHAR(100) nullable, nhãn hiển thị riêng, không làm khóa; clone giữ nhãn, legacy null | EDU-09/25/28/58 |
| edu_goal_contents | goal_id, sort_order, text, lineage_id (V32) | V35: FK edu_plan_goals CASCADE; ID nội dung giữ nguyên | EDU-09 |
| edu_themes | school_year_plan_id / team_plan_id, lineage_id (V32), sort_order, name VARCHAR(150), abbr VARCHAR(20) mặc định rỗng, start_date, end_date, festivals, note | Không ràng buộc viết tắt/ngày ở DB (V12): bản nháp lưu được khi còn soạn dở; service kiểm khi gửi/ban hành | EDU-04, EDU-05 |
| edu_breaks | school_year_plan_id / team_plan_id, lineage_id (V32), sort_order, label VARCHAR(150), start_date, end_date | Không CHECK ngày (V12), như chủ đề | — |
| edu_content_theme_ticks | content_id, theme_id | PK 2 cột; xóa theo nội dung/chủ đề | EDU-09 |
| edu_plan_events | school_year_plan_id / team_plan_id, action, ~~action_label~~, actor_id, actor_name, ~~actor_role_label~~, ~~tone~~ (V272 bỏ, thêm actor_role), note, occurred_at, deadline (DATE NULL, V105: hạn mới khi `action='unlock'` — Hiệu trưởng mở khóa kế hoạch năm/tổ, spec 004) | tone ∈ '' / ok / warn / err (theo UI) | — |
| edu_domains | name VARCHAR(150), display_label, short_label, sort_order, active, standard | UNIQUE name; seed 5 lĩnh vực chuẩn (standard, không xóa); lĩnh vực trường thêm bỏ đi thì active = false (V27) | EDU-09, EDU-11 |
| edu_branch_calendars, edu_semester_packages, edu_theme_plans, edu_day_dossiers, edu_week_plans, edu_day_plans (V256, thay ~~edu_class_docs~~) | Cột chung mỗi bảng: id (sequence chung `edu_class_doc_id_seq`, giữ id cũ), doc_key UNIQUE (`bp_` lịch nhánh, `sp_<lớp>_<kế hoạch tổ>_<1|2>` gói học kỳ, `tp_` kế hoạch chủ đề, `ds_<lớp>_<chủ đề>` hồ sơ giáo án ngày, `wp_` kế hoạch tuần, `dd_` giáo án ngày), classroom_id FK, team_plan_id FK (ON DELETE CASCADE), status (DRAFT/REVIEW/APPROVED), content JSONB object (spec 005: kế hoạch tuần có `prep`, `corners`; giáo án ngày lưu theo ngày từ V258, API tuần vẫn có `days[i].sections`, `dayGoals`, `week` theo EDU-79), approvals, history (JSONB array), sign_chain (JSONB array, EDU-18), source_doc_id (FK cùng bảng, ON DELETE SET NULL), review_round, applied_policy_revision, completion_policy, print_snapshot, completed_at, created_by, last_author_id (V254, EDU-54), updated_by, created_at, updated_at, version. Cột riêng NOT NULL: semester_no SMALLINT 1/2 (gói học kỳ); theme_id FK edu_themes (kế hoạch chủ đề, hồ sơ giáo án ngày, kế hoạch tuần, giáo án ngày); week_start DATE thứ Hai (kế hoạch tuần, giáo án ngày) | Mỗi loại tài liệu lớp một bảng (FEAT-185 phương án A, Tiền duyệt 08–09/12/2026). UNIQUE theo lớp: lịch nhánh (classroom, team_plan); gói học kỳ (+ semester_no); kế hoạch chủ đề, hồ sơ (+ theme_id); kế hoạch tuần (+ theme_id, week_start), giáo án ngày (+ day_date từ V258). Java: `EduClassDoc` lớp cha (JPA TABLE_PER_CLASS), khóa dòng từng bảng con qua `EduClassDocLocking` | EDU-12..18, EDU-54, EDU-74, EDU-75 |
| edu_plan_documents (V264) | Bảng chung của hồ sơ lớp: `doc_type` (SEMESTER, THEME, WEEK, DOSSIER, DAY), `code`, trạng thái, duyệt, `source_id`, người sửa, `lock_version`. `edu_theme_plans`, `edu_week_plans`, `edu_day_plans` chỉ còn nội dung, nối bằng `id`. `edu_semester_packages`, `edu_day_dossiers`, `edu_theme_plan_docs`, `edu_week_plan_docs`, `edu_day_plan_weeks` là view đọc ghi cho ứng dụng. |
| edu_plan_documents — bản ban hành (V266) | Mỗi lần ban hành gói học kỳ / hồ sơ chủ đề là một dòng `doc_type` = RELEASE: `source_id` = hồ sơ gốc, `version_no`, `print_snapshot`, `completed_at` = lúc ban hành. `edu_class_doc_releases` là view chỉ cho đọc và thêm, không sửa/xóa. |
| edu_plan_documents — kế hoạch năm, tổ (V267) | `doc_type` YEAR/TEAM; `edu_year_plans`, `edu_team_plans` thêm `document_id` (giữ ID cũ), bỏ cột duyệt và `legacy_team_without_source`; ứng dụng đọc ghi qua view `edu_year_plan_docs`, `edu_team_plan_docs`. |
| edu_plan_events (V268) | Lịch sử của mọi hồ sơ: hồ sơ lớp dùng `document_id` + `detail` (JSON nguyên sự kiện); bỏ cột `history`, `sign_chain`, `completion_policy` của `edu_plan_documents`. Hàm `edu_history(id)` dựng lại danh sách cho view. |
| Khớp tab 20 (V269) | (1) `edu_year_plans`, `edu_team_plans`: `id` = id dòng `edu_plan_documents` (PK + FK, dãy số chung `edu_class_doc_id_seq`, bỏ `edu_plan_id_seq`); chỉ còn `school_year_id`, `age_group_id`, `title`, `description`, `disabled`, `last_save_request_id`, `created_request_id`; tổ thêm `year_plan_id` (nguồn, NOT NULL theo EDU-91), `previous_year_plan_id`. `code`, `status`, `version_no`, `source_id`, người/thời điểm tạo, `lock_version` ở bảng chung. Ràng buộc 1 bản đang soạn / phiên bản / mã / nguồn là năm học đã ban hành cùng năm, nhóm tuổi: trigger `edu_check_age_plan`. (2) Bảng con: `school_year_plan_id` → `year_plan_id`. (3) `edu_plan_events`: `document_id` NOT NULL, thêm `review_round`; bỏ `school_year_plan_id`, `team_plan_id`, `detail` (hủy bản sửa khôi phục duyệt, bản chụp ký từ dòng RELEASE). (4) `edu_day_plans`: bỏ `week_last_author_id` (D19), `week_plan_id` cho phép NULL (D6); `edu_week_plans.day_dossier_id` (NULL, UNIQUE cùng `week_start`): phần tuần sửa trong hồ sơ ngày là dòng riêng (D13), thôi chép `weekPart` vào từng ngày. (5) `edu_plan_documents.doc_type` VARCHAR(20), `code` VARCHAR(80), mã duy nhất trừ YEAR/TEAM. View `edu_*_docs`, `edu_day_plan_weeks` giữ tên cột cũ cho ứng dụng. |
| Entity thẳng bảng chung (V270–V272, D28) | V270: kiểm nguồn kế hoạch tổ chỉ khi INSERT. V271: trigger điền `edu_week_plans.theme_plan_id`. V272: xóa dữ liệu kế hoạch giáo dục (Tiền duyệt), bỏ mọi view hồ sơ (`edu_year_plan_docs`, `edu_team_plan_docs`, `edu_branch_calendars`, `edu_semester_packages`, `edu_theme_plan_docs`, `edu_day_dossiers`, `edu_week_plan_docs`, `edu_day_plan_weeks`, `edu_class_doc_releases`, `edu_week_resource_attachments`) và hàm ghi qua view (`edu_write_*`, `edu_history`, `edu_save_history`, `edu_split_day_week`, `edu_merge_day_week`, `edu_day_fields`, `edu_day_has_input`); entity Java ghi thẳng `edu_plan_documents` + bảng riêng. `edu_plan_events`: bỏ `action_label`, `tone`, `actor_role_label` (suy từ enum `EduPlanEventAction`, `EduActorRole`), thêm `actor_role` VARCHAR(30) ∈ PRINCIPAL / VICE_PRINCIPAL / TEAM_LEADER / AUTHOR; `action` CHECK theo enum (chữ hoa). `edu_plan_documents`: bỏ `updated_by` (dùng `last_author_id`). |
| edu_branches (V261, V263) | Mẫu nhánh của kế hoạch (`classroom_id` rỗng) và nhánh của lớp (`classroom_id`, `team_plan_id`, `branch_key`, `note`, `updated_by`, `lock_version`). Tổ ban hành thì chép mẫu cho từng lớp (EDU-14). `edu_branch_calendars` từ V263 là **view chỉ đọc** suy ra từ nhánh và gói học kỳ, không còn là bảng. |
| edu_branches.note (V262) | Ghi chú của chủ đề nhánh lớp, mỗi nhánh một ghi chú (EDU-111 (9)); thay bảng edu_branch_week_notes. |
| edu_theme_plans.semester_package_id (V257) | BIGINT NULL, FK edu_semester_packages(id) ON DELETE SET NULL, có index | Trigger lấy ngày bắt đầu chủ đề trong lịch lớp, dự phòng bằng edu_themes.start_date. Thiếu gói hoặc ngoài lịch học kỳ thì để NULL. |
| edu_day_plans (V258) | day_date DATE NOT NULL từ thứ Hai đến thứ Sáu của week_start, UNIQUE (classroom_id, team_plan_id, day_date). doc_key có hậu tố _0 đến _4. content chứa phần ngày (day, goals, grid, picks, unlinked) và weekPart. Dòng thứ Hai giữ ID tuần cũ, weekShape để phục hồi các ô trống và week_last_author_id cho API tuần. | View edu_day_plan_weeks trả JSON tuần và khóa dòng thứ Hai khi cập nhật. Hai hàm edu_split_day_week và edu_merge_day_week dùng chung cho dữ liệu cũ và thao tác lưu mới. Bản phát hành đã có giữ nguyên print_snapshot. |
| Quan hệ hồ sơ lớp (V257) | Hồ sơ ngày, kế hoạch tuần và giáo án ngày đều tham chiếu kế hoạch chủ đề qua (classroom_id, team_plan_id, theme_id). Giáo án ngày tham chiếu hồ sơ qua cùng bộ cột và kế hoạch tuần qua bộ cột đó kèm week_start. | Cả năm FK là DEFERRABLE INITIALLY DEFERRED. PostgreSQL kiểm quan hệ cha – con khi commit. |
| edu_class_doc_releases | id, semester_package_id (FK edu_semester_packages) / day_dossier_id (FK edu_day_dossiers) — V256 thay class_doc_id, CHECK đúng một cột có giá trị, dossier_version BIGINT, print_snapshot JSONB (`signatures` chuỗi ký + `members` nội dung kế hoạch chủ đề và giáo án tuần lúc ban hành), approved_by (FK user_accounts), released_at TIMESTAMPTZ | Mỗi lần hồ sơ chủ đề lớp ban hành một dòng để xem lại bản cũ (V102, backfill bản APPROVED hiện có). UNIQUE (semester_package_id, dossier_version), UNIQUE (day_dossier_id, dossier_version) | EDU-73 |
| edu_settings | 1 dòng (id = 1): signers (JSON: year, branch, week → danh sách vai trò ký theo thứ tự), week_rows (JSON: key, label, canMerge, allWeek, extraLabel), workflow_policy JSONB (V87), workflow_revision BIGINT DEFAULT 0 (V87), late_return_grace_days SMALLINT NOT NULL DEFAULT 2 CHECK 0–30 (V145, EDU-94: số ngày lịch gửi lại sau lần trả lại trễ đầu tiên), meal_photo_windows (V83, jsonb `[{session, startTime, endTime, updatedBy, updatedAt}]`: khung giờ đăng ảnh bữa ăn chung toàn trường, NUT-16; chưa có bữa ⇒ chưa đăng ảnh được; entity `MealPhotoSettings` của module bán trú), updated_by, updated_at | CHECK id = 1; seed mặc định TT → PHT và 8 dòng tuần (V27); V125 thêm dòng `an_ngu` (Ăn, ngủ), đổi nhãn Hoạt động góc / ngoài trời / chiều, Góc trước Ngoài trời; workflow_policy cấu hình creators và reviewers theo 3 loại tài liệu (V87) | EDU-11, EDU-54 |
| ~~edu_document_authors~~ | **Xóa ở V254** (Tiền chốt 08/12/2026, EDU-54): thay bằng `created_by`/`owner_id` + `last_author_id` của từng hồ sơ | | EDU-54 |


Chín bảng con có hai owner header nullable; đúng một owner năm/tổ, trừ authors chọn đúng một trong ba target và class docs chỉ team_plan_id (school_year_plan_id luôn NULL). FK ghép hierarchy giữ domain/sub_domain_key và DEFERRABLE INITIALLY DEFERRED; theme→template giữ FK cùng owner cho cả năm/tổ. goal_contents/ticks suy owner qua cha; không thêm owner dư. FK/unique/index cũ được inventory và tạo riêng theo hai owner trước bỏ year_plan_id. API lớp giữ tên yearPlanId/docKey tương thích.

Lệch so với CAN_DB (đã chốt 22/10):
- Bỏ 2 cột `updated_at` lặp.
- `users` → `user_accounts`.
- Cột audit dùng `created_at`/`updated_at` như các bảng khác, thay cho `createdDate`/`updatedDate`/`createdBy`/`updatedBy`.
- Thêm `sort_order` cho `edu_breaks`.
- `edu_plan_events` chưa có cột `branch_plan_id`/`theme_plan_id`/`week_plan_id` (thêm khi có các bảng đó).
- V23 (Tiền chốt 22/10; số cũ V10 rồi V20 — đổi khi merge nhánh điểm danh G94-236 vì trùng `V10__add_school_year_lifecycle` (nay V13), +3 khi merge `dev`): bỏ `edu_plan_approvals` (trùng `issued_by`/`issued_at` + sự kiện `ISSUE`), bỏ `edu_approval_steps` (thứ tự người ký khi in làm ở task Cấu hình kế hoạch), bỏ cột `attachment_key` (UI không có đính kèm).

## Học liệu hoạt động / trình chiếu (2026-10-27)
User yêu cầu tất cả tệp dùng S3 private và đồng ý AWS SDK v2. Metadata edu_learning_resources trỏ class_doc_id; lưu activity key/signature, tên/loại/kích thước, uploader, request UUID và storage key opaque. Key/signature cùng null khi gỡ. Không binary trong JSONB; không sửa schema nội dung cũ. Tham chiếu [data-model feature002](../../specs/002-class-plan-teaching-media/data-model.md), migration V28. Không expose storage key qua response.

## Kho học liệu (module: education-plan, scope: người tạo / lớp / trường) — V126, V127, spec 900
- `edu_resource_items`: học liệu lưu một lần. `kind` FILE|LINK (CHECK: FILE có `storage_key` S3 `hoclieu/`, không `url`; LINK ngược lại), `title`, `owner_id` (kho chỉ cá nhân — EDU-84, V128 bỏ `scope`, `classroom_id`, `share_*`, `hidden`), `age_group_id` (NULL = mọi nhóm tuổi), thông tin tệp, `upload_request_id` (UNIQUE với `owner_id`), `url` ≤2000.
- `edu_resource_item_tags`: nhãn `kind` THEME|GOAL, `ref_id` (chủ đề / MT), `curriculum_goal_id` (mã mục tiêu Bộ để khớp năm sau), `name`, `school_year_id` (năm học đã dạy), `attachment_id` (FK dòng gắn ON DELETE CASCADE: có = nhãn tự thêm, gỡ dòng gắn là mất; NULL = nhãn thêm tay). UNIQUE (item, kind, ref) cho nhãn tay, (attachment, kind, ref) cho nhãn tự thêm.
- `edu_resource_attachments`: dòng gắn học liệu vào giáo án ngày: `day_plan_id` (FK edu_day_plans ON DELETE CASCADE, V256 thay `class_doc_id`, V258 trỏ vào ngày trong activity_key qua view edu_week_resource_attachments), `activity_key` (CHECK `yyyy-MM-dd#hoc|ngoai_troi|goc|chieu`), `activity_label`, `item_id` (ON DELETE RESTRICT), `sort_order` (thứ tự trong mục, trùng thì theo id), `created_by`; UNIQUE (doc, mục, học liệu).
- Chuyển dữ liệu: mỗi dòng `edu_learning_resources` → 1 học liệu MINE của người tải (giữ khóa S3), dòng đang gắn → 1 dòng gắn, nhãn chủ đề từ giáo án. Bảng cũ đã xóa ở V128 (spec 901); V128 cũng chuyển nhãn chủ đề cũ thành nhãn tự thêm theo dòng gắn (tên từ `edu_themes`, năm học của lớp).

## Danh mục Chương trình GDMN của Bộ (module: education-plan, scope: SYSTEM, chỉ đọc) — V33, V34

| Bảng | Cột chính | Ghi chú |
| --- | --- | --- |
| edu_curriculum_sources | code (unique), title, document_no, issued_date, issuer, official_url, retrieved_from_url, retrieved_at, scope_note, active | Văn bản nguồn (VBHN-01-2021-GDMN) |
| edu_curriculum_sub_domains | source_id, age_group_id, domain_id, text, sort_order (unique theo nguồn + nhóm tuổi; unique tên theo nguồn + nhóm tuổi + lĩnh vực) | V37: lĩnh vực con của Bộ (17 dòng) |
| edu_curriculum_expected_results | source_id, age_group_id, domain_id, sub_domain_id (FK, tùy chọn), group_no, text, sort_order | V37: nhóm kết quả mong đợi = tiêu đề hàng "n. …" mục D (102 dòng) |
| edu_curriculum_goals | source_id, age_group_id, domain_id, expected_result_id (FK NOT NULL, V37), goal_no, goal_text, section_ref, sort_order (unique theo nguồn + nhóm tuổi) | Mục D "Kết quả mong đợi": câu đánh số = mục tiêu; V37 bỏ sub_domain/group_no/group_text (lấy qua nhóm) |
| edu_curriculum_goal_contents | curriculum_goal_id (CASCADE), text, sort_order | Gạch đầu dòng dưới mục tiêu = nội dung |
| Dữ liệu VBHN 01/VBHN-BGDĐT | V94 hiệu chỉnh 33 dấu hai chấm và câu 5 - 7 tiếng trong catalog | Giữ ID mục tiêu và nội dung đã sao chép vào kế hoạch; migration từ chối khi dữ liệu nguồn không khớp dự kiến |
| Dữ liệu VBHN 01/VBHN-BGDĐT | V95 bổ sung 71 nội dung C và 4 mục tiêu D đã đối chiếu theo ô gộp nhóm tuổi | Giữ ID bản ghi cũ; nhân thứ tự cũ để chèn theo văn bản; preflight từ chối catalog khác baseline V94 |
| edu_curriculum_contents | source_id, age_group_id, domain_id, sub_domain_id (FK, V37), category_no, category, label, text, section_ref, sort_order | Mục C "Nội dung giáo dục theo độ tuổi" = gợi ý nội dung |
| edu_plan_goals.curriculum_goal_id | FK edu_curriculum_goals ON DELETE SET NULL | Mục tiêu trong kế hoạch lấy từ Bộ; chép theo phiên bản (EDU-25) |
| edu_plan_sub_domains.curriculum_sub_domain_id, edu_plan_expected_results.curriculum_expected_result_id | FK danh mục cùng tầng ON DELETE SET NULL (V37) | Lĩnh vực con/nhóm trong kế hoạch lấy từ Bộ; chép theo phiên bản; dữ liệu cũ gắn khi chữ trùng câu Bộ và có mục tiêu con lấy từ Bộ |

V36 bỏ bảng `edu_expected_results` (danh mục gợi ý chưa từng có dữ liệu, không client nào đọc; gợi ý theo Bộ dùng `edu_curriculum_*`, EDU-28).

V35 thay bảng `edu_goal_rows` bằng ba bảng trên, giữ id/lineage/sort_order và chuyển FK nội dung. Ba bảng dùng `edu_plan_rows_seq`; `kind` chỉ còn ở DTO. Không tự tạo cha khi dữ liệu cũ thiếu cấp. FK cha được deferred để chuyển cha trong cùng transaction; service flush cập nhật trước xóa tiêu đề cũ.

## permission_grants  (module: identity-access, scope: SYSTEM)
Mục đích: một bảng cho cả ma trận quyền theo role do Hiệu trưởng bật/tắt và ngoại lệ quyền từng người (ADR-0017). Dòng role (`role` có giá trị, `user_id` NULL): có dòng = role có quyền. Dòng người (`user_id` có giá trị, `role` NULL): GRANT/REVOKE so với ma trận. Migration: `V82__consolidate_auth_tables.sql` (gộp `role_permissions` + `user_permission_overrides` của V7/V38/V40, seed = quyền mặc định của enum `Permission`). Code: entity `RolePermission` và `UserPermissionOverride` cùng map bảng này, mỗi entity chỉ thấy phần dòng của mình (`@SQLRestriction`).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| role | VARCHAR(20) | có | Dòng role: chỉ `PRINCIPAL`/`VICE_PRINCIPAL`/`TEACHER`/`KITCHEN_STAFF`/`TEAM_LEADER` (CHECK `ck_permission_grants_role`, `TEAM_LEADER` từ V38, `PRINCIPAL` từ V193); role khác cố định trong code. `PRINCIPAL` chỉ có dòng cho 8 mã `EDU_*_EDIT/APPROVE` (API kiểm), mã khác của HT vẫn cố định. Ô tick 8 mã EDU của mọi vai trò quyết định chuỗi soạn/duyệt (`edu_settings.workflow_policy`); 8 mã này không có dòng người. `TEAM_LEADER` không phải realm role: áp cho GV có phân công `AGE_GROUP_TEAM_LEADER` còn hiệu lực | AUTH-11, AUTH-23, EDU-110 |
| user_id | BIGINT | có | Dòng người: FK `user_accounts`, người được cấp/thu quyền. Đúng một trong `role`/`user_id` có giá trị (CHECK) | AUTH-10 |
| permission_code | VARCHAR(64) | không | Mã enum `Permission` (lưu chuỗi; mã lạ bị bỏ qua khi tính quyền) | AUTH-10 |
| effect | VARCHAR(10) | có | Chỉ dòng người: `GRANT` (cộng thêm) / `REVOKE` (thu hồi phần ma trận, không trừ phần cố định); dòng role NULL | AUTH-10, AUTH-13 |
| scope | VARCHAR(10) | có | Chỉ GRANT (CHECK): `CAMPUS` = điểm trường PHT đang phân công, `SCHOOL` = mọi điểm trường (chỉ mã sửa theo mảng — API kiểm); REVOKE và dòng role NULL (ADR-0023) | AUTH-20 |
| campus_id | BIGINT | có | FK `campuses`, chỉ GRANT `scope = CAMPUS` (CHECK `ck_permission_grants_campus`): điểm trường HT giao cụ thể, PHT chỉ sửa việc đó ở điểm trường này, kể cả khác điểm trường phụ trách; NULL = điểm trường đang phân công. Migration V167 | AUTH-20 |
| reason | VARCHAR(500) | có | Lý do; bắt buộc ở dòng người | AUTH-14 |
| granted_by | BIGINT | có | FK `user_accounts`: người bật ô ma trận (null với dòng seed) / người sửa ngoại lệ gần nhất (bắt buộc, CHECK khác `user_id`) | AUTH-12, AUTH-14 |
| school_year_id | BIGINT | có | FK `school_years`, chỉ dòng người (CHECK `ck_permission_grants_year_only_user_rows`): năm học của việc HT giao riêng; chỉ tính khi năm đó đang hoạt động, năm đóng thì job ghi lịch sử "Hết hạn cùng năm học …" rồi xoá. NULL chỉ khi hệ thống chưa có năm học nào. Migration V214 | AUTH-30 |
| created_at, updated_at | TIMESTAMPTZ | không | Thời điểm tạo/sửa | — |
Index: `idx_permission_grants_school_year_id` (school_year_id) WHERE school_year_id IS NOT NULL; `uk_permission_grants_role_permission` (role, permission_code) WHERE role IS NOT NULL; `uk_permission_grants_user_permission` (user_id, permission_code) WHERE user_id IS NOT NULL.

## audit_events  (module: dùng chung, scope: theo `entity_type`)
Mục đích: nhật ký thao tác chỉ thêm, dùng chung (V229). **Chỉ nhận** lịch sử thỏa đủ: chỉ ghi thêm, chỉ để hiển thị, không bị FK nào trỏ vào, không được logic nghiệp vụ đọc lại. V229 gộp `permission_change_log` (V7, V40, V167), `food_history` (V183), `meal_plan_day_revisions` (V145). Mỗi loại map một entity riêng lọc bằng `@SQLRestriction` (`PermissionChangeLog`, `FoodHistory`, `MealPlanDayRevision`). `parent_sms_logs` không gộp mà bỏ hẳn ở V240 (trạng thái SMS gần nhất thành 2 cột trên `user_accounts`).
| Column | Type | Null | Ý nghĩa | Rule ID |
| --- | --- | --- | --- | --- |
| id | BIGINT identity | không | Khóa chính | — |
| entity_type | VARCHAR(30) | không | `PERMISSION` / `FOOD` / `MEAL_PLAN_DAY` (CHECK) | — |
| entity_id | BIGINT | có | PERMISSION: tài khoản đích (ngoại lệ người); FOOD: thực phẩm; MEAL_PLAN_DAY: tuần (`meal_plans`). Không FK (đa hình) | AUTH-14, NUT-04, NUT-08 |
| entity_key | VARCHAR(64) | có | PERMISSION: vai trò đích (ô ma trận). Đúng một trong entity_key/entity_id (CHECK) | AUTH-14 |
| action | VARCHAR(64) | không | PERMISSION: mã quyền; FOOD: `CREATED`/`UPDATED`/`STATUS_CHANGED`/`PRICE_ADJUSTED`; MEAL_PLAN_DAY: `AMENDED` | — |
| reason | VARCHAR(500) | có | Bắt buộc ở PERMISSION và MEAL_PLAN_DAY (≥ 10 ký tự, CHECK); FOOD `PRICE_ADJUSTED`: lý do đổi giá/NCC (V248) | AUTH-14, P-39, NUT-27 |
| changes | JSONB object | không | PERMISSION `{batchId, beforeState, afterState, beforeScope, afterScope, beforeCampusId, afterCampusId}`; FOOD `{field, oldValue, newValue}`; MEAL_PLAN_DAY `{menuDate, beforeNote, beforeItems, afterNote, afterItems, issues}` (items `[{session, block, dishId, dishName}]`) | AUTH-14, AUTH-20 |
| actor_id | BIGINT | có | FK `user_accounts`, người làm; bắt buộc ở PERMISSION và MEAL_PLAN_DAY | — |
| at | TIMESTAMPTZ | không | Thời điểm | — |
Index: `idx_audit_events_entity` (entity_type, entity_id, at), `idx_audit_events_key` (entity_type, entity_key, at) WHERE entity_key IS NOT NULL, `idx_audit_events_at` (entity_type, at DESC).

### theme_evaluations

Mục đích: đánh giá cuối chủ đề của lớp mọi nhóm tuổi (OBS-27). Migration: V75 (V76: theme_id = dòng gốc của chủ đề). Không khóa ngoại sang bảng kế hoạch giáo dục (lưu theme_id kèm tên, ngày).

| Cột | Kiểu | Ghi chú |
| --- | --- | --- |
| classroom_id, campus_id, school_year_id | BIGINT | lớp, điểm trường, năm học |
| theme_id, theme_name, start_date, end_date | BIGINT / VARCHAR / DATE | chủ đề (edu_themes) lúc mở bảng |
| cells | TEXT (JSON) | ô sửa tay trước khi xác nhận; cả bảng khi đã xác nhận: [{c: trẻ, g: dòng gốc MT, m: đạt, x: sửa tay}] |
| note | VARCHAR(1000) | Một số lưu ý |
| confirmed_by, confirmed_at | BIGINT / TIMESTAMPTZ | xác nhận (cùng có hoặc cùng trống) |
| updated_by, updated_at, version | | khóa lạc quan |

Ràng buộc: UNIQUE (classroom_id, theme_id); end_date ≥ start_date.

V79: child_evaluations thêm phiếu đánh giá sự phát triển cuối năm (OBS-28): `goal_results` TEXT (JSON ô GV sửa tay trước khi xác nhận; cả phiếu khi đã xác nhận: [{g: dòng gốc MT, m: đạt, x: sửa tay}]), `note_for_child`, `note_for_teacher`, `note_for_school`, `note_for_parent` VARCHAR(1000) (lưu ý điều chỉnh kế hoạch năm sau, null = để trống).

V81: child_evaluations thêm `domain_comments` TEXT (JSON {"<domainId>": "nhận xét"}, lĩnh vực chưa gắn mã dùng khóa "0") — nhận xét dưới từng lĩnh vực của phiếu cuối năm (OBS-28).

V175: `child_evaluations.sheet_presentation` TEXT nullable — JSON `{ageGroupName, teachers, principal, measurement}` chốt khi xác nhận phiếu cuối năm (OBS-28). Cân đo gồm ngày, cân nặng và chiều cao tại lúc chốt. Phiếu cũ để null, không tự backfill thông tin người ký/cân đo hiện tại thành lịch sử.

V181: `child_evaluation_events.action` thêm `TEMPLATE_DRAFTED` (CHECK `ck_child_evaluation_events_action`: AI_DRAFTED | AI_REDRAFTED | TEMPLATE_DRAFTED | EDITED | CONFIRMED) — nháp hệ thống tạo sẵn từ mẫu câu ghi vết riêng, không ghi là AI (AI-03). Vết cũ `AI_DRAFTED` giữ nguyên.
V201: `leave_requests.notice_only` BOOLEAN NOT NULL DEFAULT FALSE — đơn báo nghỉ chiều sau giờ chốt chỉ là thông báo (ATT-04, ATT-05b). Bảng mới `leave_attendance_effects` (id identity PK; leave_request_id FK → leave_requests ON DELETE CASCADE; attendance_record_id FK → attendance_records ON DELETE CASCADE; record_created; before_status, before_meals, before_absent_part, before_recorded_by, before_recorded_at; after_recorded_at NOT NULL; UK (leave_request_id, attendance_record_id); CHECK ck_leave_attendance_effect_snapshot) lưu trạng thái điểm danh trước/sau khi đơn nghỉ áp dụng để hủy đơn không ghi đè thao tác của giáo viên.
V202: `attendance_cutoffs` thêm 8 mốc lịch sinh hoạt (TIME NOT NULL có mặc định): dropoff_open_from 06:30, morning_start 07:00, morning_end 11:00, afternoon_start 13:30, pickup_start 15:00, full_day_pickup_from 15:00 (Cần chốt 25/11/2026, phương án A; trước là 15:30), pickup_end 17:00, afternoon_end 17:00. Đổi số V184 → V191 → V196 khi merge dev và nhánh G94-467 25/11/2026.

V171: child_evaluations thêm nguồn bản nháp (OBS-34, AI-01): `draft_source` VARCHAR(10) NOT NULL DEFAULT 'TEMPLATE' (CHECK TEMPLATE | AI), `draft_model` VARCHAR(100) và `draft_prompt_version` VARCHAR(60) (chỉ có khi nguồn là AI). Nháp cũ đều là mẫu câu nên mặc định TEMPLATE; không lưu prompt hay phản hồi thô (AI-05).

V74: daily_activity_results.goals_effort gộp vào goals_not_met (bỏ mức "Cần cố gắng", OBS-15).

## Bảng đánh giá học kỳ theo lớp — 05/11/2026

`semester_assessments`: FK classroom_id → classrooms, campus_id → campuses, school_year_id → school_years, confirmed_by → user_accounts; unique(classroom_id,semester_no). period_start/end là kỳ cấu hình; note; result_snapshot TEXT chốt domains/goals/children/counts; confirmed_at; version optimistic. Mỗi lớp-năm (lớp gắn một năm) có tối đa hai bảng, không thay child_evaluations cũ.


`nutrition_group_settings` (V170) đã gộp vào cột `age_groups.nutrition_enabled` ở V241 (quan hệ 1–1); bỏ `updated_by`/`updated_at` riêng của cờ.

## inspection_day_grants — đã bỏ (V242, 05/12/2026)
Từng lưu yêu cầu và quyền HT mở ghi biên bản ngày đã qua (V174). INS-05 đổi: ngày đã qua ghi kèm lý do, lý do nằm ở `inspection_sheets.history` (sự kiện `PAST_EDITED`); lịch sử yêu cầu mở cũ bỏ cùng bảng.

## evaluation_revisions  (module: learning-observation, scope: CHILD)
Mục đích: bản đánh giá đã xác nhận bị thay bằng bản sửa lại (OBS-30). Migration: `V210__evaluation_revisions.sql`. Cột: id, kind (`THEME`/`SEMESTER`/`YEAR`), evaluation_id (bảng theo kind, không FK), snapshot (nội dung bản cũ), replaced_by (FK `user_accounts`), replaced_at. Chỉ thêm, không sửa, không xóa.
