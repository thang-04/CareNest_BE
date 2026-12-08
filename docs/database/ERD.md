# ERD

> Status: **ĐANG ĐIỀN** — cập nhật cùng thay đổi với migration. Chi tiết cột: `DATA_DICTIONARY.md`. Mô hình khái niệm đầy đủ: `docs/business/DOMAIN_MODEL.md`.

## identity-access, school-structure, child (V1–V3)
Liên kết phụ huynh–trẻ (nguồn scope phụ huynh) là `child_guardians.user_id` (V63), không có bảng riêng.

```mermaid
erDiagram
    user_accounts ||--o{ staff_assignments : "được phân công"
    campuses ||--o{ classrooms : "có"
    school_years ||--o{ classrooms : "có"
    campuses |o--o{ staff_assignments : "VP/bếp"
    classrooms |o--o{ staff_assignments : "GV"
    classrooms ||--o{ enrollments : "có"
    children ||--o{ enrollments : "học"

    user_accounts {
        BIGINT id PK
        VARCHAR keycloak_user_id UK "JWT sub"
        VARCHAR username UK
        VARCHAR status "ACTIVE|INACTIVE"
    }
    campuses {
        BIGINT id PK
        VARCHAR code UK
        VARCHAR name
    }
    school_years {
        BIGINT id PK
        VARCHAR name UK
        DATE start_date
        DATE end_date
    }
    classrooms {
        BIGINT id PK
        BIGINT campus_id FK
        BIGINT school_year_id FK
        VARCHAR name
    }
    staff_assignments {
        BIGINT id PK
        BIGINT user_id FK
        VARCHAR staff_role "PRINCIPAL|VICE_PRINCIPAL|TEACHER|KITCHEN_STAFF"
        BIGINT campus_id FK "VP/bếp"
        BIGINT classroom_id FK "GV"
        DATE valid_from
        DATE valid_to "NULL = đang hiệu lực"
    }
    children {
        BIGINT id PK
        VARCHAR code UK "V63"
        VARCHAR full_name
        DATE date_of_birth
        VARCHAR status "V63: ACTIVE|PENDING_PLACEMENT|LEFT"
        BIGINT intake_campus_id FK "V63: khi chưa có lớp"
    }
    enrollments {
        BIGINT id PK
        BIGINT child_id FK
        BIGINT classroom_id FK
        DATE valid_from
        DATE valid_to
    }
```

## education-plan — năm/tổ và cây mục tiêu (V35, V96/V97 candidate)

```mermaid
erDiagram
    edu_year_plans |o--o{ edu_plan_sub_domains : school_year_plan_id
    edu_team_plans |o--o{ edu_plan_sub_domains : team_plan_id
    edu_year_plans |o--o{ edu_plan_expected_results : school_year_plan_id
    edu_team_plans |o--o{ edu_plan_expected_results : team_plan_id
    edu_year_plans |o--o{ edu_plan_goals : school_year_plan_id
    edu_team_plans |o--o{ edu_plan_goals : team_plan_id
    edu_year_plans |o--o{ edu_team_plans : curriculum_source_plan_id
    edu_year_plans |o--o{ edu_team_plans : previous_source_plan_id
    edu_team_plans ||--o{ edu_branch_calendars : team_plan_id
    edu_team_plans ||--o{ edu_semester_packages : team_plan_id
    edu_team_plans ||--o{ edu_theme_plans : team_plan_id
    edu_team_plans ||--o{ edu_day_dossiers : team_plan_id
    edu_team_plans ||--o{ edu_week_plans : team_plan_id
    edu_team_plans ||--o{ edu_day_plans : team_plan_id
    edu_semester_packages |o--o{ edu_theme_plans : semester_package_id
    edu_theme_plans ||--o| edu_day_dossiers : class_team_theme
    edu_theme_plans ||--o{ edu_week_plans : class_team_theme
    edu_theme_plans ||--o{ edu_day_plans : class_team_theme
    edu_week_plans ||--o| edu_day_plans : class_team_theme_week
    edu_day_dossiers ||--o{ edu_day_plans : class_team_theme
    edu_semester_packages |o--o{ edu_class_doc_releases : semester_package_id
    edu_day_dossiers |o--o{ edu_class_doc_releases : day_dossier_id
    edu_day_plans ||--o{ edu_resource_attachments : day_plan_id
    edu_week_plans ||--o{ daily_activity_results : week_plan_id
    edu_team_plans ||--o{ edu_team_review_items : team_plan_id
    edu_year_plans ||--o{ edu_team_review_items : source_plan_id
    edu_year_plans |o--o{ edu_themes : school_year_plan_id
    edu_team_plans |o--o{ edu_themes : team_plan_id
    edu_year_plans |o--o{ edu_breaks : school_year_plan_id
    edu_team_plans |o--o{ edu_breaks : team_plan_id
    edu_year_plans |o--o{ edu_plan_events : school_year_plan_id
    edu_team_plans |o--o{ edu_plan_events : team_plan_id
    edu_year_plans |o--o{ edu_plan_branch_templates : school_year_plan_id
    edu_team_plans |o--o{ edu_plan_branch_templates : team_plan_id
    edu_themes ||--o{ edu_plan_branch_templates : same_owner
    edu_domains ||--o{ edu_plan_sub_domains : categorizes
    edu_domains ||--o{ edu_plan_expected_results : categorizes
    edu_domains ||--o{ edu_plan_goals : categorizes
    edu_plan_sub_domains |o--o{ edu_plan_expected_results : groups
    edu_plan_sub_domains |o--o{ edu_plan_goals : goals
    edu_plan_expected_results |o--o{ edu_plan_goals : goals
    edu_plan_goals ||--o{ edu_goal_contents : contents
    edu_curriculum_sub_domains |o--o{ edu_curriculum_expected_results : groups
    edu_curriculum_expected_results ||--o{ edu_curriculum_goals : goals
    edu_curriculum_sub_domains |o--o{ edu_plan_sub_domains : source
    edu_curriculum_expected_results |o--o{ edu_plan_expected_results : source
    edu_curriculum_goals |o--o{ edu_plan_goals : source
    edu_goal_contents ||--o{ edu_content_theme_ticks : ticks
    edu_themes ||--o{ edu_content_theme_ticks : ticks
```

Schema đích V97 chỉ kiểm trên scratch; chưa áp dụng DB đang dùng. Header năm/tổ có ID từ `edu_plan_id_seq` chung, self-source trong từng bảng, không cột plan_level. Ba bảng cây dùng `edu_plan_rows_seq`; FK cha ghép với mỗi school_year_plan_id/team_plan_id và domain_id, giữ deferred semantics. FK goal→group kiểm sub_domain_key để sub của goal và group khớp kể cả NULL. Cấp cha tùy chọn theo user 29/10/2026; không đổi rows/kind API. Chi tiết: [ADR-0021](../decisions/ADR-0021-year-plan-goal-hierarchy.md).
Người soạn (EDU-54, V235): mỗi hồ sơ chỉ lưu người tạo (`created_by`, V236 đổi tên từ `owner_id` ở kế hoạch năm/tổ) và người soạn cuối (`last_author_id`); bảng `edu_document_authors` đã xóa.
## child — tiếp nhận trẻ, phụ huynh trên hồ sơ, khai báo sức khỏe (V63)

```mermaid
erDiagram
    campuses |o--o{ children : "tiếp nhận (chưa có lớp)"
    children ||--o| child_profiles : "hành chính"
    children ||--o{ child_guardians : "phụ huynh trên hồ sơ (≤3)"
    user_accounts |o--o{ child_guardians : "đã kích hoạt"
    children ||--o| child_health_declarations : "khai báo sức khỏe"
    child_health_declarations ||--o{ child_allergies : "dị ứng"
    children ||--o{ child_health_declaration_history : "lịch sử khai báo"
    children ||--o{ child_history : "lịch sử hồ sơ"
    user_accounts ||--o{ parent_sms_logs : "SMS tài khoản"
    user_accounts ||--o{ auth_tokens : "token mật khẩu, mã kích hoạt"

    child_profiles {
        BIGINT child_id PK "FK children"
        VARCHAR premature "YES|NO"
        VARCHAR payment_source "BHYT"
    }
    child_guardians {
        BIGINT id PK
        BIGINT child_id FK
        SMALLINT position "0-2"
        VARCHAR phone "UK cùng child_id"
        VARCHAR citizen_id "UK cùng child_id"
        BIGINT user_id FK "NULL = chưa kích hoạt"
    }
    child_health_declarations {
        BIGINT child_id PK "FK children"
        VARCHAR allergies_state
        VARCHAR tb_contact_state "REPORTED|NONE_REPORTED"
    }
    child_allergies {
        BIGINT id PK
        BIGINT child_id FK
        VARCHAR name
    }
    child_health_declaration_history {
        BIGINT id PK
        BIGINT child_id FK
        VARCHAR action
        JSONB allergy_change
        JSONB history_change
    }
    child_history {
        BIGINT id PK
        BIGINT child_id FK
        VARCHAR action
        JSONB changes
    }
    parent_sms_logs {
        BIGINT id PK
        BIGINT user_id FK
        VARCHAR purpose
        VARCHAR status "SENT|FAILED"
    }
    auth_tokens {
        VARCHAR token_key PK
        VARCHAR kind "PASSWORD|ACTIVATION|OTP_LIMIT|REVOKED_SESSION"
        BIGINT user_id FK
        VARCHAR secret_hash
        INTEGER attempts
        TIMESTAMPTZ expires_at
        TIMESTAMPTZ consumed_at
    }
```
`child_code_sequences` (số thứ tự mã trẻ theo năm) không có quan hệ.

## identity-access — phân quyền (V7, ADR-0017)

```mermaid
erDiagram
    user_accounts |o--o{ permission_grants : "ngoại lệ (user_id) / granted_by"
    user_accounts ||--o{ audit_events : "actor (PERMISSION: entity_id = target_user)"

    permission_grants {
        BIGINT id PK
        VARCHAR role "dòng role: VICE_PRINCIPAL|TEACHER|KITCHEN_STAFF|TEAM_LEADER"
        BIGINT user_id FK "dòng người; đúng một trong role/user_id"
        VARCHAR permission_code
        VARCHAR effect "GRANT|REVOKE, chỉ dòng người"
        VARCHAR scope "CAMPUS|SCHOOL, chỉ GRANT"
        BIGINT granted_by FK "khác user_id"
    }
    audit_events {
        BIGINT id PK
        VARCHAR entity_type "PERMISSION|FOOD|MEAL_PLAN_DAY"
        BIGINT entity_id "user đích / thực phẩm / tuần"
        VARCHAR entity_key "role đích"
        VARCHAR action "mã quyền"
        JSONB changes "trước/sau"
        BIGINT actor_id FK
    }
```

## Bảng đánh giá học kỳ theo lớp — 05/11/2026

`semester_assessments`: FK classroom_id → classrooms, campus_id → campuses, school_year_id → school_years, confirmed_by → user_accounts; unique(classroom_id,semester_no). period_start/end là kỳ cấu hình; note; result_snapshot TEXT chốt domains/goals/children/counts; confirmed_at; version optimistic. Mỗi lớp-năm (lớp gắn một năm) có tối đa hai bảng, không thay child_evaluations cũ.
