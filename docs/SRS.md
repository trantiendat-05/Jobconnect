# SRS – JobConnect

## 1. Mục đích

JobConnect là nền tảng tuyển dụng trực tuyến kết nối ứng viên với nhà tuyển dụng. Tài liệu mô tả yêu cầu sản phẩm và làm cơ sở cho thiết kế API, dữ liệu, kiểm thử và triển khai. Đây là tài liệu thiết kế, chưa phải đặc tả triển khai chi tiết.

## 2. Phạm vi

Hệ thống hỗ trợ đăng ký và xác thực, quản lý hồ sơ ứng viên/nhà tuyển dụng, công ty, danh mục và kỹ năng; đăng và tìm kiếm việc làm; lưu việc làm, ứng tuyển bằng CV; thông báo; quản trị hệ thống. Tin được công khai ngay khi nhà tuyển dụng đăng thành công, không qua bước duyệt Admin.

**Công nghệ:** Java 17, Spring Boot 3, Spring Data JPA/Hibernate, Spring Security/JWT, PostgreSQL trên Supabase, Redis, REST, React + Vite, JUnit 5 + Mockito, Swagger/OpenAPI và Docker.

## 3. Người dùng và quyền

- **Guest:** xem tin công khai, danh mục/kỹ năng và thông tin công ty công khai; đăng ký, đăng nhập.
- **Candidate:** một tài khoản có đúng một vai trò; quản lý hồ sơ, kỹ năng, CV; tìm kiếm/lưu tin; ứng tuyển và theo dõi đơn của mình.
- **Employer:** quản lý hồ sơ và một công ty do chính mình sở hữu; đăng tin sau khi tạo công ty; sửa/đóng tin thuộc công ty mình; xem và cập nhật đơn ứng tuyển cho các tin của mình.
- **Admin:** quản lý toàn hệ thống, bao gồm tài khoản, danh mục, kỹ năng, công ty, tin và dữ liệu vận hành.

Mỗi user có một role duy nhất. Danh sách vai trò tài khoản: `CANDIDATE`, `EMPLOYER`, `ADMIN`; `GUEST` là trạng thái chưa xác thực, không phải role lưu trong bảng Roles.

## 4. Yêu cầu chức năng

### 4.1 Xác thực và tài khoản

- FR-01: Cho phép đăng ký theo hai luồng riêng Candidate và Employer.
- FR-02: Cho phép đăng nhập, làm mới access token, đăng xuất/thu hồi refresh token và xem tài khoản hiện tại.
- FR-03: Phân quyền theo role; một tài khoản chỉ có một role.
- FR-04: Người dùng chỉ cập nhật thông tin tài khoản (email, mật khẩu) và hồ sơ thuộc mình qua các chức năng riêng; không tự sửa role hoặc trạng thái tài khoản. Admin có thể khóa/mở khóa tài khoản.
- FR-05: Tài khoản `is_active=false` không thể đăng nhập hoặc dùng API được bảo vệ. Khi Admin khóa tài khoản đang hoạt động, hệ thống tăng `token_version` lên 1 và thu hồi mọi Refresh Token chưa thu hồi. Access JWT phải mang `token_version`; mỗi request bảo vệ kiểm tra tài khoản còn hoạt động và version JWT khớp DB. Mở khóa không giảm/reset version hoặc phục hồi Refresh Token; người dùng phải đăng nhập lại. Email của tài khoản bị khóa vẫn tồn tại và không thể đăng ký lại bằng email đó.

### 4.2 Ứng viên

- FR-06: Candidate quản lý hồ sơ, kỹ năng và chỉ quản lý CV thuộc quyền sở hữu của mình.
- FR-07: Candidate chỉ xóa CV của mình khi CV không được Application nào tham chiếu. Nếu CV là mặc định và còn CV khác, Candidate phải đặt CV khác làm mặc định trước; nếu không còn CV khác thì được xóa CV mặc định. Khi xóa hợp lệ, xóa bản ghi và file storage tương ứng. Lỗi giữa database và storage phải được xử lý an toàn bằng retry bền vững hoặc reconciliation; không để file mồ côi/thiếu file mà không có cơ chế xử lý.
- FR-08: Candidate xem/tìm kiếm/lọc tin OPEN và chưa hết hạn (`expires_at > now()`). Tin CLOSED, HIDDEN hoặc hết hạn không nhận ứng tuyển.
- FR-09: Candidate lưu/bỏ lưu tin; mỗi cặp candidate–job chỉ có một bản ghi lưu.
- FR-10: Candidate đã đăng nhập có thể ứng tuyển bằng CV của chính mình; không được ứng tuyển hai lần vào cùng một Job.
- FR-11: Candidate xem đơn của mình và chỉ được rút đơn từ PENDING hoặc REVIEWING sang WITHDRAWN.

### 4.3 Nhà tuyển dụng

- FR-12: Employer tạo và quản lý tối đa một công ty của mình; mỗi công ty có một Employer sở hữu. Employer không được truy cập/quản lý công ty của Employer khác.
- FR-13: Employer phải có công ty trước khi đăng tin.
- FR-14: Employer đăng tin gắn với công ty của mình và danh mục; tin được tạo ở trạng thái OPEN và công khai ngay sau khi đăng thành công, không cần Admin duyệt.
- FR-15: Job có trạng thái OPEN, CLOSED, HIDDEN. Employer chỉ sửa/đóng Job thuộc công ty mình; không được mở lại Job CLOSED hoặc HIDDEN. Admin quản lý tin toàn hệ thống và có thể ẩn tin (OPEN → HIDDEN), không mở lại tin đã đóng/ẩn. Job hết hạn khi `expires_at <= now()`; không cần lưu trạng thái EXPIRED. Job CLOSED, HIDDEN hoặc hết hạn không nhận ứng tuyển.
- FR-16: Employer xem đơn và CV gắn với đơn của tin thuộc công ty mình, và chỉ chuyển Application: PENDING → REVIEWING/ACCEPTED/REJECTED; REVIEWING → ACCEPTED/REJECTED. Employer không được chuyển đơn sang WITHDRAWN.

### 4.4 Danh mục, kỹ năng, thông báo và quản trị

- FR-17: Người dùng xem danh mục/kỹ năng; Admin tạo, sửa, bật/tắt danh mục/kỹ năng.
- FR-18: Hệ thống tạo thông báo cho các sự kiện nghiệp vụ đã xác định trong triển khai; người nhận xem và đánh dấu đã đọc.
- FR-19: Admin có quyền quản lý toàn bộ hệ thống và dữ liệu; mọi thao tác vẫn phải tuân thủ ràng buộc toàn vẹn.
- FR-20: Application có trạng thái PENDING, REVIEWING, ACCEPTED, REJECTED, WITHDRAWN. Khi tạo đơn, trạng thái là PENDING. Chỉ có các chuyển đổi: Employer sở hữu tin chuyển PENDING → REVIEWING/ACCEPTED/REJECTED và REVIEWING → ACCEPTED/REJECTED; Candidate sở hữu đơn chuyển PENDING/REVIEWING → WITHDRAWN. ACCEPTED, REJECTED, WITHDRAWN là trạng thái cuối; không cho chuyển tiếp khác.

## 5. Yêu cầu phi chức năng

- NFR-01: API REST dùng JSON và mã HTTP thống nhất: 400 cho đầu vào không hợp lệ; 401 cho chưa xác thực hoặc token không hợp lệ/hết hạn/bị thu hồi, tài khoản khóa, hay token_version không khớp; 403 cho người đã xác thực nhưng không có quyền; 404 cho tài nguyên không tồn tại hoặc ownership bị che; 409 cho xung đột dữ liệu/trạng thái. Khi endpoint che ownership, trả 404 thống nhất cho tài nguyên không tồn tại và tài nguyên ngoài quyền.
- NFR-02: Mật khẩu phải được băm an toàn; API bảo vệ bằng Spring Security/JWT; mỗi request bảo vệ xác minh `Users.is_active` và `token_version` hiện tại, ngoài chữ ký và thời hạn JWT. Refresh Token được quản lý/thu hồi; không lưu token dạng rõ trong DB theo thiết kế đề xuất.
- NFR-03: Kiểm tra quyền sở hữu ở phía server cho hồ sơ, CV, công ty, tin và đơn; không tin dữ liệu owner gửi từ client.
- NFR-04: Dùng ràng buộc DB cho tính duy nhất và khóa ngoại; giao dịch đảm bảo ứng tuyển không trùng và không vượt qua trạng thái tin.
- NFR-05: Hỗ trợ phân trang, sắp xếp và lọc danh sách; chỉ cache dữ liệu phù hợp bằng Redis và có chính sách vô hiệu hóa khi cập nhật.
- NFR-06: OpenAPI/Swagger mô tả endpoint, schema, xác thực và lỗi.
- NFR-07: Có kiểm thử đơn vị/tích hợp phù hợp bằng JUnit 5 và Mockito; các luồng phân quyền và ràng buộc nghiệp vụ cần được kiểm thử.
- NFR-08: Dịch vụ đóng gói Docker; cấu hình môi trường và bí mật không nhúng trong mã nguồn.
- NFR-09: Dữ liệu thời gian lưu theo `TIMESTAMPTZ` UTC; giao diện hiển thị theo múi giờ người dùng.
- NFR-10: Tài liệu và thông báo lỗi dễ hiểu bằng tiếng Việt; giao diện web dùng được trên màn hình phổ biến.

## 6. Quy tắc và giới hạn

Áp dụng các quy tắc đã chốt trong tài liệu này và API/Database Design. Đặc biệt, tin công khai ngay sau đăng; Candidate phải đăng nhập; CV phải thuộc Candidate; tin đóng/ẩn/hết hạn không nhận ứng tuyển; Employer tự quản lý một công ty và chỉ thao tác tin của công ty đó; khóa tài khoản làm mất hiệu lực token cũ kể cả sau mở khóa.

## 7. Điểm cần xác nhận

Các trạng thái Job/Application, chuyển trạng thái, khóa tài khoản và điều kiện xóa CV đã được thống nhất với API/Database Design. Còn cần xác nhận: storage provider và cơ chế retry/reconciliation cụ thể khi xóa CV; cách tạo tài khoản Admin; giới hạn phân trang, độ dài và tải tệp; danh sách sự kiện thông báo; các enum employment_type, workplace_type, proficiency và currency. `GUEST` là actor chưa đăng nhập, không phải role tài khoản lưu DB.
