# ERD – JobConnect

Sơ đồ gồm đúng 15 bảng theo `DATABASE_DESIGN.md`. Mọi khóa UUID do tầng ứng dụng Java sinh; Roles dùng SMALLINT với ID seed ổn định. Guest là actor chưa đăng nhập, không có bản ghi trong Roles.

```mermaid
erDiagram
  Roles ||--o{ Users : role_id
  Users ||--o| CandidateProfiles : user_id
  Users ||--o| EmployerProfiles : user_id
  Users ||--o| Companies : owner_id
  Categories ||--o{ Jobs : category_id
  Companies ||--o{ Jobs : company_id
  Users ||--o{ Jobs : created_by
  Jobs ||--o{ JobSkills : job_id
  Skills ||--o{ JobSkills : skill_id
  CandidateProfiles ||--o{ CandidateSkills : candidate_id
  Skills ||--o{ CandidateSkills : skill_id
  CandidateProfiles ||--o{ Resumes : candidate_id
  CandidateProfiles ||--o{ Applications : candidate_id
  Jobs ||--o{ Applications : job_id
  Resumes ||--o{ Applications : resume_id
  CandidateProfiles ||--o{ SavedJobs : candidate_id
  Jobs ||--o{ SavedJobs : job_id
  Users ||--o{ Notifications : user_id
  Users ||--o{ RefreshTokens : user_id

  Roles {
    smallint id PK
    varchar(30) code UK
    varchar(80) name
    timestamptz created_at
  }
  Users {
    uuid id PK
    smallint role_id FK
    varchar(320) email UK
    varchar(255) password_hash
    boolean is_active
    integer token_version "NOT NULL DEFAULT 0"
    timestamptz email_verified_at
    timestamptz last_login_at
    timestamptz created_at
    timestamptz updated_at
  }
  CandidateProfiles {
    uuid id PK
    uuid user_id FK_UK
    varchar(150) full_name
    varchar(30) phone
    varchar(200) headline
    text bio
    varchar(200) location
    timestamptz created_at
    timestamptz updated_at
  }
  EmployerProfiles {
    uuid id PK
    uuid user_id FK_UK
    varchar(150) full_name
    varchar(30) phone
    varchar(150) job_title
    timestamptz created_at
    timestamptz updated_at
  }
  Companies {
    uuid id PK
    uuid owner_id FK_UK
    varchar(200) name
    text description
    varchar(2048) website
    varchar(150) industry
    varchar(50) size
    varchar(300) address
    varchar(2048) logo_url
    timestamptz created_at
    timestamptz updated_at
  }
  Categories {
    uuid id PK
    varchar(120) name UK
    text description
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  Jobs {
    uuid id PK
    uuid company_id FK
    uuid created_by FK
    uuid category_id FK
    varchar(200) title
    text description
    text requirements
    text benefits
    varchar(30) employment_type
    varchar(30) workplace_type
    varchar(200) location
    numeric(14,2) salary_min
    numeric(14,2) salary_max
    char(3) currency
    varchar(20) status
    timestamptz published_at
    timestamptz expires_at
    timestamptz created_at
    timestamptz updated_at
  }
  Skills {
    uuid id PK
    varchar(100) name UK
    text description
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  JobSkills {
    uuid job_id PK_FK
    uuid skill_id PK_FK
  }
  CandidateSkills {
    uuid candidate_id PK_FK
    uuid skill_id PK_FK
    varchar(30) proficiency
    timestamptz created_at
  }
  Resumes {
    uuid id PK
    uuid candidate_id FK
    varchar(150) title
    varchar(1024) storage_key UK
    varchar(255) original_filename
    varchar(120) content_type
    bigint file_size_bytes
    boolean is_default
    timestamptz created_at
    timestamptz updated_at
  }
  Applications {
    uuid id PK
    uuid candidate_id FK
    uuid job_id FK
    uuid resume_id FK
    text cover_letter
    varchar(20) status
    timestamptz applied_at
    timestamptz updated_at
  }
  SavedJobs {
    uuid id PK
    uuid candidate_id FK
    uuid job_id FK
    timestamptz created_at
  }
  Notifications {
    uuid id PK
    uuid user_id FK
    varchar(50) type
    varchar(200) title
    text body
    varchar(50) resource_type
    uuid resource_id
    timestamptz read_at
    timestamptz created_at
  }
  RefreshTokens {
    uuid id PK
    uuid user_id FK
    varchar(255) token_hash UK
    timestamptz expires_at
    timestamptz revoked_at
    timestamptz created_at
    varchar(500) user_agent
    inet ip_address
  }
```

## Quan hệ và ràng buộc chính

- `Users.role_id` tham chiếu Roles. `CandidateProfiles.user_id` và `EmployerProfiles.user_id` tham chiếu Users, mỗi cột UNIQUE; loại profile phải khớp role và một user không có đồng thời hai loại profile.
- `Companies.owner_id` tham chiếu Users và UNIQUE: mỗi Employer quản lý tối đa một Company; mỗi Company thuộc một Employer. Role Employer và quyền sở hữu được kiểm tra ở tầng nghiệp vụ.
- Jobs tham chiếu Companies, Users qua `created_by`, và Categories. Employer chỉ sửa/đóng Job của Company mình; Admin có thể ẩn tin. Trạng thái Job là OPEN/CLOSED/HIDDEN; hết hạn theo `expires_at <= now()`, không có trạng thái EXPIRED và không mở lại CLOSED/HIDDEN.
- JobSkills và CandidateSkills dùng PK kép như hai FK thành phần.
- Applications tham chiếu CandidateProfiles, Jobs và Resumes. UNIQUE `(candidate_id, job_id)` ngăn Candidate ứng tuyển hai lần cùng Job. CV phải thuộc Candidate trong Application; `resume_id` dùng RESTRICT/NO ACTION để không xóa CV đang được Application tham chiếu.
- Mỗi Candidate tối đa một Resume mặc định, được bảo đảm bằng partial unique index `(candidate_id) WHERE is_default=true`. Candidate chỉ xóa CV của mình; nếu CV mặc định còn CV khác thì phải đặt CV khác mặc định trước khi xóa.
- SavedJobs có UNIQUE `(candidate_id, job_id)`. Notifications và RefreshTokens tham chiếu Users.
- Users có `token_version INTEGER NOT NULL DEFAULT 0`. Khi Admin khóa tài khoản đang hoạt động, tăng version và thu hồi RefreshTokens chưa thu hồi. Access JWT mang version; API được bảo vệ kiểm tra `is_active` và đối chiếu version với Users hiện tại. Mở khóa không reset version.
- CHECK của Jobs.status: OPEN/CLOSED/HIDDEN. CHECK của Applications.status: PENDING/REVIEWING/ACCEPTED/REJECTED/WITHDRAWN. Chuyển trạng thái theo actor và ownership được kiểm tra ở tầng nghiệp vụ.
- Một số quy tắc xuyên bảng (role của owner, Employer tạo Job cho Company mình, Resume của Candidate trong Application) không thể được bảo đảm bằng FK đơn lẻ và cần kiểm tra phía server.
