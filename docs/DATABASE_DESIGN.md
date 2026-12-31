# Database Design – JobConnect

## 1. Quy ước

- PostgreSQL; tất cả PK kiểu UUID được sinh thống nhất tại tầng ứng dụng Java trước khi ghi. PostgreSQL chỉ lưu UUID, không khai báo `DEFAULT`, extension hay cơ chế DB tự sinh UUID. Mọi FK tham chiếu UUID dùng đúng kiểu UUID tương ứng. Ngoại lệ Roles dùng SMALLINT với ID seed ổn định. Thời điểm dùng `TIMESTAMPTZ`; chuỗi dùng `VARCHAR` có giới hạn hợp lý hoặc `TEXT`; tiền lương dùng `NUMERIC`, không dùng số thực dấu phẩy động.
- Tên bảng/cột snake_case. `created_at`/`updated_at` là thời điểm UTC. Mặc định không dùng xóa cascade cho hồ sơ nghiệp vụ; hành vi xóa/ẩn cần chốt.
- Ký hiệu: PK khóa chính, FK khóa ngoại, UQ duy nhất, IDX chỉ mục. Tất cả FK đều được index ở các cột thường dùng để join/lọc (PostgreSQL không tự tạo index cho phía tham referencing).

## 2. Bảng và cột

### 2.1 Roles

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | SMALLINT | PK |
| code | VARCHAR(30) | UQ, NOT NULL: `CANDIDATE`, `EMPLOYER`, `ADMIN` |
| name | VARCHAR(80) | NOT NULL |
| created_at | TIMESTAMPTZ | NOT NULL |

Seed dữ liệu role. `GUEST` không lưu trong bảng.

### 2.2 Users

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| role_id | SMALLINT | FK Roles.id, NOT NULL, IDX |
| email | VARCHAR(320) | NOT NULL, UQ; nên chuẩn hóa chữ thường khi ghi |
| password_hash | VARCHAR(255) | NOT NULL |
| is_active | BOOLEAN | NOT NULL, mặc định true; false nghĩa là tài khoản bị khóa |
| token_version | INTEGER | NOT NULL, mặc định 0; phiên bản thu hồi access token |
| email_verified_at | TIMESTAMPTZ | NULL |
| last_login_at | TIMESTAMPTZ | NULL |
| created_at / updated_at | TIMESTAMPTZ | NOT NULL |

### 2.3 CandidateProfiles

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| user_id | UUID | FK Users.id, NOT NULL, UQ |
| full_name | VARCHAR(150) | NOT NULL |
| phone | VARCHAR(30) | NULL |
| headline | VARCHAR(200) | NULL |
| bio | TEXT | NULL |
| location | VARCHAR(200) | NULL |
| created_at / updated_at | TIMESTAMPTZ | NOT NULL |

### 2.4 EmployerProfiles

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| user_id | UUID | FK Users.id, NOT NULL, UQ |
| full_name | VARCHAR(150) | NOT NULL |
| phone | VARCHAR(30) | NULL |
| job_title | VARCHAR(150) | NULL |
| created_at / updated_at | TIMESTAMPTZ | NOT NULL |

### 2.5 Companies

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| owner_id | UUID | FK Users.id, NOT NULL, UQ, IDX |
| name | VARCHAR(200) | NOT NULL |
| description | TEXT | NULL |
| website | VARCHAR(2048) | NULL |
| industry | VARCHAR(150) | NULL |
| size | VARCHAR(50) | NULL |
| address | VARCHAR(300) | NULL |
| logo_url | VARCHAR(2048) | NULL |
| created_at / updated_at | TIMESTAMPTZ | NOT NULL |

Tầng nghiệp vụ xác minh owner có role EMPLOYER. UNIQUE(owner_id) thực thi một công ty tối đa cho mỗi Employer.

### 2.6 Categories

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| name | VARCHAR(120) | NOT NULL, UQ |
| description | TEXT | NULL |
| is_active | BOOLEAN | NOT NULL, mặc định true |
| created_at / updated_at | TIMESTAMPTZ | NOT NULL |

### 2.7 Jobs

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| company_id | UUID | FK Companies.id, NOT NULL, IDX |
| created_by | UUID | FK Users.id, NOT NULL, IDX |
| category_id | UUID | FK Categories.id, NOT NULL, IDX |
| title | VARCHAR(200) | NOT NULL |
| description | TEXT | NOT NULL |
| requirements | TEXT | NULL |
| benefits | TEXT | NULL |
| employment_type | VARCHAR(30) | NOT NULL; ví dụ FULL_TIME, PART_TIME, CONTRACT |
| workplace_type | VARCHAR(30) | NOT NULL; ví dụ ONSITE, HYBRID, REMOTE |
| location | VARCHAR(200) | NULL |
| salary_min / salary_max | NUMERIC(14,2) | NULL; CHECK không âm và min ≤ max nếu cả hai có |
| currency | CHAR(3) | NULL; mã tiền tệ ISO 4217 nếu có lương |
| status | VARCHAR(20) | NOT NULL, CHECK IN (`OPEN`, `CLOSED`, `HIDDEN`); mặc định `OPEN` khi Employer đăng thành công |
| published_at | TIMESTAMPTZ | NOT NULL khi đăng thành công |
| expires_at | TIMESTAMPTZ | NOT NULL |
| created_at / updated_at | TIMESTAMPTZ | NOT NULL |

Tin mới đăng thành công có status OPEN và công khai ngay. Tin CLOSED, HIDDEN hoặc hết hạn (`expires_at <= now()`) không công khai/không nhận đơn. Không tự động mở lại CLOSED/HIDDEN. Có thể thêm CHECK `salary_min >= 0`, `salary_max >= 0`, và `salary_min <= salary_max` khi cả hai khác NULL.

### 2.8 Skills

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| name | VARCHAR(100) | NOT NULL, UQ |
| description | TEXT | NULL |
| is_active | BOOLEAN | NOT NULL, mặc định true |
| created_at / updated_at | TIMESTAMPTZ | NOT NULL |

### 2.9 JobSkills

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| job_id | UUID | PK một phần, FK Jobs.id, NOT NULL |
| skill_id | UUID | PK một phần, FK Skills.id, NOT NULL |

PK kép `(job_id, skill_id)`; thêm IDX `skill_id` để tìm job theo kỹ năng.

### 2.10 CandidateSkills

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| candidate_id | UUID | PK một phần, FK CandidateProfiles.id, NOT NULL |
| skill_id | UUID | PK một phần, FK Skills.id, NOT NULL |
| proficiency | VARCHAR(30) | NULL; danh sách mức cần chốt |
| created_at | TIMESTAMPTZ | NOT NULL |

PK kép `(candidate_id, skill_id)`; IDX `skill_id`.

### 2.11 Resumes

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| candidate_id | UUID | FK CandidateProfiles.id, NOT NULL, IDX |
| title | VARCHAR(150) | NOT NULL |
| storage_key | VARCHAR(1024) | NOT NULL, UQ; vị trí object storage, không phải nội dung file |
| original_filename | VARCHAR(255) | NOT NULL |
| content_type | VARCHAR(120) | NOT NULL |
| file_size_bytes | BIGINT | NOT NULL, CHECK > 0 |
| is_default | BOOLEAN | NOT NULL, mặc định false |
| created_at / updated_at | TIMESTAMPTZ | NOT NULL |

CV chỉ được truy cập qua kiểm tra candidate sở hữu. `storage_key` duy nhất giúp định danh chính xác file cần xóa. Tạo partial UQ index trên `candidate_id WHERE is_default=true` để mỗi Candidate có tối đa một CV mặc định. Cơ chế lưu file ngoài 15 bảng chưa được xác định; khi xóa, không xóa Resume còn được Applications tham chiếu. Xóa DB và object storage không thể là một transaction nguyên tử: xóa bản ghi DB trước, sau đó xóa object idempotently; nếu xóa object lỗi, retry bền vững hoặc reconciliation scan phải so khớp object trong namespace CV với `Resumes.storage_key`, dọn file mồ côi sau thời gian an toàn, và ghi log/giám sát đến khi hoàn tất. Không cần thêm bảng nếu dùng được cơ chế retry/reconciliation hiện có; cần chốt cách vận hành theo storage provider.

### 2.12 Applications

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| candidate_id | UUID | FK CandidateProfiles.id, NOT NULL |
| job_id | UUID | FK Jobs.id, NOT NULL |
| resume_id | UUID | FK Resumes.id, NOT NULL |
| cover_letter | TEXT | NULL |
| status | VARCHAR(20) | NOT NULL, CHECK IN (`PENDING`, `REVIEWING`, `ACCEPTED`, `REJECTED`, `WITHDRAWN`); mặc định `PENDING` |
| applied_at | TIMESTAMPTZ | NOT NULL |
| updated_at | TIMESTAMPTZ | NOT NULL |

UQ `(candidate_id, job_id)`; IDX `(job_id, status, applied_at)` và `(candidate_id, applied_at)`. Phải kiểm tra resume thuộc candidate. Trạng thái khởi tạo là PENDING. Chuyển trạng thái được kiểm soát ở tầng nghiệp vụ theo mục 4; CHECK chỉ giới hạn tập giá trị, không thể tự bảo đảm chuyển trạng thái theo actor.

### 2.13 SavedJobs

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| candidate_id | UUID | FK CandidateProfiles.id, NOT NULL |
| job_id | UUID | FK Jobs.id, NOT NULL |
| created_at | TIMESTAMPTZ | NOT NULL |

UQ `(candidate_id, job_id)`; IDX `(candidate_id, created_at)`.

### 2.14 Notifications

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| user_id | UUID | FK Users.id, NOT NULL, IDX |
| type | VARCHAR(50) | NOT NULL |
| title | VARCHAR(200) | NOT NULL |
| body | TEXT | NOT NULL |
| resource_type | VARCHAR(50) | NULL |
| resource_id | UUID | NULL; liên kết logic, không FK đa hình |
| read_at | TIMESTAMPTZ | NULL |
| created_at | TIMESTAMPTZ | NOT NULL |

IDX `(user_id, created_at DESC)` và có thể dùng partial index unread `(user_id, created_at DESC) WHERE read_at IS NULL`.

### 2.15 RefreshTokens

| Cột | Kiểu | Ràng buộc / ý nghĩa |
|---|---|---|
| id | UUID | PK |
| user_id | UUID | FK Users.id, NOT NULL, IDX |
| token_hash | VARCHAR(255) | NOT NULL, UQ |
| expires_at | TIMESTAMPTZ | NOT NULL |
| revoked_at | TIMESTAMPTZ | NULL |
| created_at | TIMESTAMPTZ | NOT NULL |
| user_agent | VARCHAR(500) | NULL |
| ip_address | INET | NULL |

## 3. Tóm tắt khóa và index

- PK đơn trên mọi bảng ngoại trừ bảng nối JobSkills/CandidateSkills dùng PK kép.
- UQ bắt buộc: Users.email; Roles.code; CandidateProfiles.user_id; EmployerProfiles.user_id; Companies.owner_id; Categories.name; Skills.name; Resumes.storage_key; Applications(candidate_id, job_id); SavedJobs(candidate_id, job_id); RefreshTokens.token_hash.
- FK: Users.role_id; hai profile.user_id; Companies.owner_id; Jobs.company_id/created_by/category_id; JobSkills.job_id/skill_id; CandidateSkills.candidate_id/skill_id; Resumes.candidate_id; Applications.candidate_id/job_id/resume_id; SavedJobs.candidate_id/job_id; Notifications.user_id; RefreshTokens.user_id.
- Thêm index cho mọi FK; cùng với index truy vấn Jobs (status, expires_at), (category_id, status, published_at), (company_id, status), Applications, SavedJobs và Notifications như trên. Index full-text tìm kiếm nội dung job có thể bổ sung sau khi chốt cách tìm kiếm.
- Cụ thể các index nghiệp vụ: Jobs `(status, expires_at, published_at DESC)`, `(category_id, status, published_at DESC)`, `(company_id, status, published_at DESC)`; Applications `(job_id, status, applied_at DESC)`, `(candidate_id, applied_at DESC)`; SavedJobs `(candidate_id, created_at DESC)`; Notifications `(user_id, created_at DESC)` và partial unread `(user_id, created_at DESC) WHERE read_at IS NULL`. Tạo index cho các FK chưa được bao phủ bởi index composite, như JobSkills.skill_id, CandidateSkills.skill_id và Applications.resume_id; tránh tạo index đơn dư thừa khi cột đã là prefix của index composite.
- Resumes: UQ `storage_key` và partial UQ `(candidate_id) WHERE is_default=true` để không có hai CV mặc định cho cùng Candidate.

## 4. Trạng thái dữ liệu

- Role: CANDIDATE / EMPLOYER / ADMIN.
- Job: OPEN / CLOSED / HIDDEN. OPEN hiển thị nếu chưa hết hạn; CLOSED, HIDDEN và hết hạn không nhận ứng tuyển. Hết hạn xác định bằng `expires_at <= now()`; không cần trạng thái EXPIRED. OPEN → CLOSED do Employer sở hữu tin; OPEN → HIDDEN do Admin. Không chuyển CLOSED/HIDDEN về OPEN và không tự động mở lại.
- Application: PENDING / REVIEWING / ACCEPTED / REJECTED / WITHDRAWN. PENDING → REVIEWING/ACCEPTED/REJECTED do Employer của công ty sở hữu Job; REVIEWING → ACCEPTED/REJECTED do Employer đó; PENDING hoặc REVIEWING → WITHDRAWN do Candidate sở hữu đơn. ACCEPTED, REJECTED và WITHDRAWN là cuối, không có chuyển tiếp. Tạo đơn đặt PENDING.
- Resume: `is_default`; không lưu trạng thái khác.
- Notification: chưa đọc khi `read_at IS NULL`, đã đọc khi có thời điểm.
- RefreshToken: hiệu lực khi chưa revoked và chưa hết hạn.
- User: `is_active=true` cho phép đăng nhập/xác thực API; `is_active=false` khóa tài khoản. Khi Admin chuyển tài khoản đang hoạt động sang khóa, tăng `token_version` đúng 1 và đặt `revoked_at` cho mọi RefreshToken chưa thu hồi của user. Mở khóa chỉ đổi `is_active=true`, không giảm/đặt lại `token_version` và không khôi phục refresh token. Access JWT phải mang token_version lúc phát hành; mỗi API được bảo vệ kiểm tra user đang active và claim bằng giá trị DB hiện tại. UNIQUE Users.email vẫn giữ email của user bị khóa, ngăn đăng ký lại bằng email đó.
- Category/Skill/User: bật/tắt qua `is_active`.
- employment_type, workplace_type, proficiency, currency và notification type cần danh sách enum/giá trị được xác nhận.

## 5. Quy tắc toàn vẹn cần tầng dịch vụ

1. role_id phải phù hợp loại profile; không tạo cả hai profile cho cùng user.
2. Companies.owner_id phải là Employer; Jobs.created_by phải là owner của company_id.
3. Candidate chỉ ứng tuyển bằng Resume có cùng candidate_id; UNIQUE cặp candidate/job chống nộp trùng.
4. Ứng tuyển chỉ thành công khi Job.status = OPEN và expires_at > thời điểm hiện tại. Dùng transaction/đồng bộ phù hợp để tránh race với thao tác đóng/ẩn tin.
5. Employer chỉ sửa/đóng job và đọc đơn khi company.owner_id bằng user hiện tại.
6. Chuyển Application phải kiểm tra cả trạng thái nguồn và actor sở hữu trong transaction; không chỉ nhận status đích tùy ý. CHECK của cột status chỉ chặn giá trị ngoài danh sách.
7. PostgreSQL FK đơn không đảm bảo được các điều kiện xuyên bảng trên; kiểm tra trong service và kiểm thử.
8. Không xóa Resume khi có Application tham chiếu; FK Applications.resume_id dùng RESTRICT/NO ACTION, không CASCADE. Xóa mặc định chỉ được khi không còn CV khác hoặc sau khi Candidate đặt CV khác làm mặc định. Partial UQ index bảo đảm tối đa một CV mặc định mỗi Candidate.
9. Khi xóa Resume, bảo đảm dọn object storage qua retry/reconciliation idempotent nếu lỗi xảy ra sau khi xóa bản ghi. Reconciliation đối chiếu object trong namespace CV với toàn bộ `Resumes.storage_key`; file không còn bản ghi được dọn sau thời gian an toàn, có log/giám sát.
10. Mọi API được bảo vệ phải kiểm tra `Users.is_active` hiện tại sau xác thực chữ ký/thời hạn JWT; không chỉ dựa vào claims trong access token. Login/refresh từ chối user bị khóa.
11. Khi xác thực JWT, nếu `Users.is_active=false` hoặc claim `token_version` khác `Users.token_version`, từ chối với `401 Unauthorized`. Mở khóa không giảm version nên mọi access token phát hành trước lần khóa tiếp tục không hợp lệ; chỉ đăng nhập lại mới phát hành access token với version mới. Refresh token đã thu hồi khi khóa không được dùng lại.

## 6. Các quyết định còn thiếu

Đề bài chưa kèm schema đã thống nhất ngoài 15 bảng và các ràng buộc nêu rõ. Bộ trạng thái Job/Application và chuyển đổi nêu trong tài liệu này đã theo yêu cầu hiện tại. Cần xác nhận enum employment_type/workplace_type/proficiency, storage provider và cơ chế retry/reconciliation cụ thể, giới hạn CV, cách tạo Admin, retention và quy tắc uniqueness tên category/skill. Thiết kế các cột ngoài những trường được yêu cầu là đề xuất để review, không khẳng định schema đã được phê duyệt.
