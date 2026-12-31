# API Design – JobConnect

## 1. Quy ước chung

- Base path: `/api/v1`; JSON UTF-8; UUID trong path/body. Thời gian ISO-8601 có offset.
- JWT access token gửi `Authorization: Bearer <token>`. Mỗi access token chứa `token_version` bằng giá trị hiện tại trong `Users.token_version` lúc phát hành. Refresh token chỉ dùng ở endpoint auth; lưu trữ an toàn phía client. Role lấy từ token và được xác minh server-side.
- Danh sách dùng `page` (0-based), `size`, `sort`; phản hồi phân trang gồm `content`, `page`, `size`, `totalElements`, `totalPages`.
- Lỗi chuẩn: `{ "code": "...", "message": "...", "fieldErrors": [], "timestamp": "...", "path": "..." }`.
- Quy tắc lỗi áp dụng thống nhất: `401 Unauthorized` khi chưa đăng nhập hoặc access/refresh token không hợp lệ, hết hạn, bị thu hồi, tài khoản không hoạt động, hay `token_version` không khớp; `403 Forbidden` khi đã xác thực nhưng không có quyền; `404 Not Found` khi tài nguyên không tồn tại hoặc endpoint chủ động che tài nguyên không thuộc quyền truy cập; `409 Conflict` khi xung đột dữ liệu hoặc chuyển trạng thái không hợp lệ; `400 Bad Request` khi đầu vào không hợp lệ. Khi che ownership, trả 404 nhất quán cho cả trường hợp không tồn tại và trường hợp tồn tại nhưng không thuộc quyền; nếu endpoint không che, trả 403 cho ownership/role bị từ chối.
- Mọi endpoint dưới đây là thiết kế đề xuất; payload/schema cụ thể cần OpenAPI hoàn thiện trước triển khai. Không nhận user/owner/candidate ID đáng tin từ client nếu có thể xác định từ JWT.

## 2. Xác thực và tài khoản

| Method | Endpoint | Mục đích | Quyền |
|---|---|---|---|
| POST | `/auth/register/candidate` | Đăng ký Candidate và profile | Guest |
| POST | `/auth/register/employer` | Đăng ký Employer và profile | Guest |
| POST | `/auth/login` | Đăng nhập, phát access/refresh token | Guest |
| POST | `/auth/refresh` | Làm mới access token, luân chuyển refresh token | Có refresh token hợp lệ |
| POST | `/auth/logout` | Thu hồi refresh token hiện hành | Đã đăng nhập |
| GET | `/users/me` | Xem tài khoản hiện tại | Candidate, Employer, Admin |
| PATCH | `/users/me/account` | Cập nhật email tài khoản; role và trạng thái không được cập nhật qua endpoint này | Candidate, Employer, Admin (chỉ tài khoản của mình) |
| POST | `/users/me/password` | Đổi mật khẩu; cập nhật `password_hash` sau khi xác minh mật khẩu hiện tại | Candidate, Employer, Admin (chỉ tài khoản của mình) |
| POST | `/auth/email-verification/request` | Gửi yêu cầu xác minh email | Candidate, Employer, Admin |
| POST | `/auth/email-verification/confirm` | Xác minh email và ghi `email_verified_at` | Guest (token xác minh) |
| GET | `/admin/users` | Tìm/xem tài khoản | Admin |
| GET | `/admin/users/{userId}` | Xem tài khoản | Admin |
| PATCH | `/admin/users/{userId}/status` | Khóa/mở khóa tài khoản bằng `isActive` | Admin |

## 3. Nội dung công khai, công ty và catalog

| Method | Endpoint | Mục đích | Quyền |
|---|---|---|---|
| GET | `/jobs` | Tìm/lọc tin OPEN chưa hết hạn; phân trang | Guest, Candidate, Employer, Admin |
| GET | `/jobs/{jobId}` | Chi tiết tin công khai còn hiệu lực | Guest, Candidate, Employer, Admin |
| GET | `/companies/{companyId}` | Xem thông tin công ty công khai | Guest, Candidate, Employer, Admin |
| GET | `/companies/{companyId}/jobs` | Danh sách tin công khai của công ty | Mọi actor |
| GET | `/categories` | Danh mục đang hoạt động | Mọi actor |
| GET | `/skills` | Kỹ năng đang hoạt động, có tìm kiếm | Mọi actor |
| POST | `/admin/categories` | Tạo danh mục | Admin |
| PATCH | `/admin/categories/{categoryId}` | Sửa/bật tắt danh mục | Admin |
| POST | `/admin/skills` | Tạo kỹ năng | Admin |
| PATCH | `/admin/skills/{skillId}` | Sửa/bật tắt kỹ năng | Admin |

Query `/jobs`: `q`, `categoryId`, `location`, `employmentType`, `workplaceType`, `salaryMin`, `salaryMax`, `skillIds`, `page`, `size`, `sort`. Guest không truy cập CV hoặc dữ liệu ứng viên.

## 4. Candidate

| Method | Endpoint | Mục đích | Quyền |
|---|---|---|---|
| GET | `/candidates/me/profile` | Xem hồ sơ Candidate | Candidate sở hữu |
| PATCH | `/candidates/me/profile` | Cập nhật hồ sơ | Candidate sở hữu |
| GET | `/candidates/me/skills` | Danh sách kỹ năng | Candidate sở hữu |
| PUT | `/candidates/me/skills` | Thay thế danh sách kỹ năng | Candidate sở hữu |
| GET | `/candidates/me/resumes` | Danh sách CV | Candidate sở hữu |
| POST | `/candidates/me/resumes` | Đăng ký/tải lên CV theo storage integration | Candidate sở hữu |
| PATCH | `/candidates/me/resumes/{resumeId}` | Cập nhật metadata/đặt mặc định | Candidate sở hữu |
| DELETE | `/candidates/me/resumes/{resumeId}` | Xóa CV thuộc Candidate hiện tại theo quy tắc CV đã dùng/mặc định | Candidate sở hữu |
| GET | `/candidates/me/resumes/{resumeId}/download` | Lấy file hoặc URL tải có kiểm soát | Candidate sở hữu |
| PUT | `/candidates/me/saved-jobs/{jobId}` | Lưu tin (idempotent theo UNIQUE) | Candidate |
| DELETE | `/candidates/me/saved-jobs/{jobId}` | Bỏ lưu tin | Candidate |
| GET | `/candidates/me/saved-jobs` | Xem tin đã lưu | Candidate |
| POST | `/jobs/{jobId}/applications` | Ứng tuyển; body chứa resumeId và coverLetter tùy chọn | Candidate |
| POST | `/candidates/me/applications/{applicationId}/withdraw` | Rút đơn của chính Candidate; chỉ khi PENDING hoặc REVIEWING | Candidate sở hữu |
| GET | `/candidates/me/applications` | Xem đơn của chính mình | Candidate |
| GET | `/candidates/me/applications/{applicationId}` | Chi tiết đơn của chính mình | Candidate |

Ứng tuyển trả `201`; trả `409` nếu đã ứng tuyển hoặc tin đóng/hết hạn; trả `403` nếu Candidate đã xác thực nhưng CV không thuộc mình (hoặc `404` nếu endpoint áp dụng chính sách che ownership). Job/candidate được xác định và kiểm tra phía server.

## 5. Employer

| Method | Endpoint | Mục đích | Quyền |
|---|---|---|---|
| GET | `/employers/me/profile` | Xem hồ sơ Employer | Employer sở hữu |
| PATCH | `/employers/me/profile` | Cập nhật hồ sơ Employer | Employer sở hữu |
| POST | `/employers/me/company` | Tạo công ty (một công ty tối đa) | Employer |
| GET | `/employers/me/company` | Xem công ty của mình | Employer |
| PATCH | `/employers/me/company` | Cập nhật công ty của mình | Employer |
| POST | `/employers/me/jobs` | Đăng tin; công khai ngay với trạng thái OPEN | Employer có công ty |
| GET | `/employers/me/jobs` | Xem tin của công ty mình, gồm tin đóng | Employer |
| GET | `/employers/me/jobs/{jobId}` | Chi tiết tin thuộc công ty mình | Employer sở hữu |
| PATCH | `/employers/me/jobs/{jobId}` | Sửa nội dung tin thuộc công ty mình; không nhận trường status | Employer sở hữu |
| POST | `/employers/me/jobs/{jobId}/close` | Chuyển tin OPEN sang CLOSED thuộc công ty mình | Employer sở hữu |
| GET | `/employers/me/jobs/{jobId}/applications` | Danh sách đơn ứng tuyển vào tin của mình | Employer sở hữu |
| GET | `/employers/me/applications/{applicationId}` | Xem đơn thuộc tin của công ty mình | Employer sở hữu |
| GET | `/employers/me/applications/{applicationId}/resume` | Tải CV đính kèm đơn thuộc tin của công ty mình | Employer sở hữu |
| PATCH | `/employers/me/applications/{applicationId}/status` | Chuyển đơn PENDING sang REVIEWING/ACCEPTED/REJECTED hoặc REVIEWING sang ACCEPTED/REJECTED | Employer sở hữu tin |

Server lấy owner/company từ token; không cho phép Employer chỉ định company khác. API download CV ứng viên phải kiểm tra Employer có quyền xem đơn liên quan.

## 6. Thông báo

| Method | Endpoint | Mục đích | Quyền |
|---|---|---|---|
| GET | `/notifications` | Danh sách thông báo của user hiện tại | Candidate, Employer, Admin |
| PATCH | `/notifications/{notificationId}/read` | Đánh dấu đã đọc | Chủ thông báo |
| POST | `/notifications/read-all` | Đánh dấu toàn bộ đã đọc | Chủ thông báo |

## 7. Admin

| Method | Endpoint | Mục đích | Quyền |
|---|---|---|---|
| GET | `/admin/companies` | Tìm và quản lý công ty toàn hệ thống | Admin |
| GET | `/admin/jobs` | Tìm và quản lý tin toàn hệ thống | Admin |
| POST | `/admin/jobs/{jobId}/hide` | Chuyển tin OPEN sang HIDDEN, loại khỏi danh sách công khai | Admin |
| GET | `/admin/applications` | Tra cứu đơn toàn hệ thống | Admin |
| GET | `/admin/notifications` | Tra cứu thông báo hệ thống khi cần | Admin |

## 8. Hợp đồng nghiệp vụ API

- Tin chỉ xuất hiện ở endpoint công khai khi `status=OPEN` và `expires_at > now()`.
- Bộ trạng thái Job là `OPEN`, `CLOSED`, `HIDDEN`. Tin hết hạn (`expires_at <= now()`) không công khai và không nhận đơn, dù status chưa đổi. Employer đăng tin thành công tạo tin OPEN và công khai ngay. Employer chỉ sửa/đóng tin thuộc công ty mình; Admin có thể quản lý tin toàn hệ thống và ẩn tin. Không API nào tự mở lại tin CLOSED/HIDDEN; không hỗ trợ mở lại trong thiết kế này.
- `PATCH /employers/me/jobs/{jobId}` chỉ cập nhật nội dung/các trường tin, không nhận `status`; đóng tin qua endpoint `/close`. Admin ẩn tin qua `/hide`. Không endpoint nào mở lại tin CLOSED/HIDDEN.
- Đăng tin thành công trả `201 Created` và trạng thái công khai ngay; không có endpoint duyệt tin.
- Application tạo mới ở `PENDING`. Employer chỉ được chuyển `PENDING → REVIEWING`, `PENDING → ACCEPTED`, `PENDING → REJECTED`, `REVIEWING → ACCEPTED` hoặc `REVIEWING → REJECTED`. Candidate chỉ được chuyển đơn của mình từ `PENDING` hoặc `REVIEWING` sang `WITHDRAWN`. `ACCEPTED`, `REJECTED`, `WITHDRAWN` là trạng thái cuối; không được chuyển tiếp hoặc sửa tùy ý. Trạng thái đích/nguồn không hợp lệ trả `409`; sai quyền trả `403`; tài nguyên không tìm thấy (hoặc bị che do ownership) trả `404`.
- API cập nhật Users không nhận `role`, `roleId`, `isActive` hoặc `status`; chỉ Admin có endpoint quản trị trạng thái tài khoản. Role không đổi sau đăng ký qua các API này.
- Khi Admin khóa tài khoản đang hoạt động (`isActive=false`), backend trong cùng thao tác tăng `Users.token_version` lên 1 và thu hồi toàn bộ RefreshTokens chưa thu hồi của user. Gọi khóa lặp lại khi tài khoản đã khóa không tăng thêm version. Login và refresh token của tài khoản khóa bị từ chối. Mỗi request API được bảo vệ phải kiểm tra `Users.is_active=true` và so sánh `token_version` trong JWT với `Users.token_version` hiện tại sau khi xác minh chữ ký/thời hạn. Nếu tài khoản không hoạt động hoặc version không khớp, trả `401`; vì thế access token cũ không thể hoạt động lại sau mở khóa. Admin mở khóa chỉ đặt `is_active=true`, không giảm/reset version và không khôi phục refresh token; người dùng phải đăng nhập lại để nhận token chứa version hiện tại. Users.email có UNIQUE nên email còn tồn tại không thể đăng ký lại, kể cả tài khoản đang khóa.
- Xóa CV chỉ áp dụng cho Resume thuộc Candidate lấy từ JWT. Nếu Applications đang tham chiếu `resume_id`, trả `409 Conflict`. Nếu CV là mặc định và Candidate còn CV khác, yêu cầu Candidate đặt CV khác làm mặc định trước; nếu không còn CV nào khác, được xóa CV mặc định. Khi xóa hợp lệ, xóa bản ghi và file storage tương ứng. Vì PostgreSQL và object storage không chung transaction, API chỉ xác nhận hoàn tất khi xóa file thành công; lỗi sau khi xóa bản ghi trả `202 Accepted` với trạng thái dọn file đang chờ và phải được xử lý bằng retry bền vững hoặc reconciliation scan đối chiếu storage với `Resumes.storage_key`. Cơ chế phải idempotent, có log/giám sát và xóa file mồ côi; không được để lỗi bị bỏ qua.
- Các API khóa tài khoản/xóa CV trả `200` khi cập nhật/xóa hoàn tất; thao tác xóa file còn chờ xử lý trả `202`; ownership bị từ chối trả `403` hoặc `404` nếu endpoint che tài nguyên; CV còn được Application tham chiếu hoặc CV mặc định cần thay thế trước trả `409`; dữ liệu sai trả `400`. Quy tắc xác thực `401` áp dụng trước kiểm tra quyền tài nguyên.
- Fields được dùng bởi API: profile fields nằm trong CandidateProfiles/EmployerProfiles; company fields nằm trong Companies; trạng thái tài khoản và xác minh nằm trong Users; fields đơn/tin tương ứng Applications/Jobs. ID owner/candidate lấy từ JWT.
- Mọi thao tác theo tài nguyên phải kiểm tra quan hệ sở hữu tại server. Với endpoint chọn che ownership, trả `404` nhất quán cho tài nguyên không tồn tại và tài nguyên ngoài quyền; endpoint không che trả `403` cho tài nguyên ngoài quyền. Vai trò hợp lệ nhưng ownership không hợp lệ là `403` (hoặc `404` theo chính sách che); role không hợp lệ là `403`.
- Với `PATCH .../applications/{applicationId}/status`, body chỉ nhận `status` đích. `PENDING → REVIEWING | ACCEPTED | REJECTED`; `REVIEWING → ACCEPTED | REJECTED`; Employer không được đặt `WITHDRAWN`. Candidate rút bằng endpoint riêng: `PENDING | REVIEWING → WITHDRAWN`. Từ `ACCEPTED`, `REJECTED`, `WITHDRAWN` không có chuyển đổi hợp lệ. Endpoint trả `200` khi thành công, `409` khi chuyển đổi không hợp lệ, `403` nếu actor không được phép, `404` nếu không tìm thấy (hoặc bị che do ownership).
- Endpoint Employer tải CV phải kiểm tra Application → Job → Company.owner_id; quyền sở hữu CV của Candidate không cấp quyền tải công khai.
- Chống ứng tuyển trùng bằng cả validation và UNIQUE DB; xử lý xung đột DB thành `409`.
- Swagger/OpenAPI cần mô tả Bearer JWT, role, body/response, validation, phân trang và lỗi cho từng endpoint.

## 9. Điểm cần xác nhận

Các trường request/response chi tiết, storage provider/cơ chế retry hoặc reconciliation cụ thể, cách tạo Admin, filter/sort, giới hạn phân trang/rate limit và các thao tác quản trị ngoài việc ẩn tin chưa được chốt. Bộ trạng thái và chuyển đổi Application/Job đã được thống nhất trong tài liệu này; SRS/USE_CASE/ERD tham chiếu hiện có thể còn mô tả trạng thái cũ và cần được đồng bộ trong lần cập nhật tài liệu tương ứng.
