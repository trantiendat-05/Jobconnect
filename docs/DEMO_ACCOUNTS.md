# Tài khoản demo JobConnect — chỉ dùng localhost

Đây là tài khoản và thông tin cá nhân **hư cấu**, được tạo theo yêu cầu cho môi trường demo JobConnect. Email dùng miền `.test`, không phải địa chỉ nhận thư thật. Không dùng các mật khẩu này cho tài khoản cá nhân hoặc dịch vụ production.

Website: http://127.0.0.1:5173 · Swagger: http://localhost:8080/swagger-ui/index.html

| Vai trò | Email đại diện | Mật khẩu demo |
|---|---|---|
| Admin | `admin@demo.jobconnect.test` | `JobConnect-Demo-2026!` |
| Employer | `employer01@demo.jobconnect.test` | `JobConnect-Demo-2026!` |
| Candidate có CV và đơn | `candidate01@demo.jobconnect.test` | `JobConnect-Demo-2026!` |
| Candidate có CV và đơn khác | `candidate02@demo.jobconnect.test` | `JobConnect-Demo-2026!` |
| Candidate chưa có CV | `candidate11@demo.jobconnect.test` | `JobConnect-Demo-2026!` |

Các tài khoản còn lại: `employer01` đến `employer15`, `candidate01` đến `candidate30`, cùng đuôi `@demo.jobconnect.test`. Mật khẩu khởi tạo giống bảng trên, được lưu trong database bằng BCrypt với salt riêng. Công cụ seed không đặt lại mật khẩu, trạng thái hay dữ liệu nếu tài khoản đã tồn tại và được người dùng sửa sau đó.

Employer 01 quản lý **Công ty Công nghệ Mây Lụa**. Candidate 01–10 mỗi người có một CV PDF tiếng Việt và sáu đơn ứng tuyển; 20 Candidate còn lại có hồ sơ/kỹ năng, có thể tải CV của mình lên khi demo. Không dùng CV của Candidate khác.

## Bộ dữ liệu

- 46 tài khoản: 1 Admin, 15 Employer, 30 Candidate.
- 15 công ty, 12 danh mục, 40 kỹ năng.
- 100 tin: 80 `OPEN` (70 còn hạn, 10 hết hạn), 12 `CLOSED`, 8 `HIDDEN` khi khởi tạo.
- 60 đơn: 12 `PENDING`, 12 `REVIEWING`, 12 `ACCEPTED`, 12 `REJECTED`, 12 `WITHDRAWN`.
- 50 việc đã lưu, 80 thông báo, 10 PDF trong private bucket `resumes`.
- Các tin hết hạn giữ trạng thái `OPEN`, không tạo `EXPIRED`. Các đơn là dữ liệu lịch sử có thời điểm nộp trong hạn và đúng sở hữu CV.
- Thông báo demo dùng chuỗi `DEMO` trong cột text `type`, không bổ sung enum hoặc ràng buộc nghiệp vụ mới. `proficiency` để trống vì thiết kế chưa chốt bộ mức độ.

## Chạy công cụ thủ công

Yêu cầu: Java 17, Node.js, Chrome/Edge và các dependency frontend đã cài. Công cụ dùng cấu hình trong `backend/.env`; không đưa credentials Supabase vào lệnh hoặc tài liệu.

```powershell
cd backend
# Chỉ kiểm tra kế hoạch; không ghi database hoặc Storage
powershell -ExecutionPolicy Bypass -File tools/seed-demo.ps1

# Chỉ chạy khi có quyền thêm dữ liệu vào project được cấu hình
powershell -ExecutionPolicy Bypass -File tools/seed-demo.ps1 -Apply

# Đối chiếu số lượng và 10 file PDF, không thêm dữ liệu
powershell -ExecutionPolicy Bypass -File tools/seed-demo.ps1 -VerifyOnly

# Kiểm tra đăng nhập 3 role và website localhost bằng trình duyệt
node tools/demo/verify-demo.mjs
```

Công cụ nằm ngoài source khởi động Spring Boot; không tự chạy khi Backend khởi động, build hoặc test thông thường. Không chạy Flyway và không tạo/sửa schema. Việc kiểm tra đăng nhập tạo/thu hồi refresh token của tài khoản demo và cập nhật lần đăng nhập của chính các tài khoản đó theo AuthService hiện có.

## Idempotency và bảo vệ dữ liệu

- UUID được sinh tại Java theo namespace cố định `jobconnect-vietnam-demo-v1`.
- Chỉ dùng `INSERT ... ON CONFLICT (PK) DO NOTHING`. Không có câu lệnh UPDATE/DELETE dữ liệu nghiệp vụ. Gặp ID/email thuộc tài khoản khác thì dừng.
- Danh mục/kỹ năng trùng tên đang hoạt động được tái sử dụng; không chỉnh sửa bản ghi gốc. Trường hợp tên trùng bản ghi bị tắt thì dừng để tránh tự thay đổi nghiệp vụ.
- Dùng transaction và advisory lock cho thao tác seed; file được upload với `x-upsert=false`, không ghi đè object có sẵn.
- Cache PDF, dấu vân tay file và báo cáo nằm trong `backend/.demo-seed/`, đã được Git ignore. Nếu lỗi giữa Storage và database, giữ cache để chạy lại an toàn. Reconciliation hiện có vẫn xử lý object mồ côi sau khoảng chờ.
- Khi chạy lại, công cụ giữ nguyên dữ liệu hiện có, kể cả nếu người dùng đã sửa nội dung demo. Không mở lại Job đã đóng/ẩn, không đổi lại trạng thái Application hoặc đặt lại mật khẩu.
- Số lượng **toàn database** có thể lớn hơn bộ demo nếu đã có dữ liệu từ trước. Báo cáo phân biệt số bản ghi mới của lần chạy và số bản ghi thuộc bộ demo.

Không có credentials Supabase trong tài liệu này. Nếu mở Backend ra mạng ngoài, cần hạn chế truy cập và xem xét lại các tài khoản demo có mật khẩu công khai trước khi chia sẻ.
