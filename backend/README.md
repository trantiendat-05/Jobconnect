# Chạy JobConnect cục bộ

Java 17; giữ nguyên `ddl-auto=validate`. Không chạy Flyway để khởi động hệ thống hiện tại.

Từ thư mục backend, chạy `powershell -ExecutionPolicy Bypass -File tools/start-local.ps1`.
Script tắt Flyway, giữ cấu hình Storage/reconciliation trong `.env` và che thông tin kết nối trong output. Có thể truyền `-DisableReconciliation` để tắt riêng tác vụ dọn file; khi đó adapter từ chối upload/xóa CV để bảo đảm luôn có cơ chế dọn file. Nếu chưa có JWT secret, script tạo khóa tạm trong bộ nhớ cho phiên chạy; token mất hiệu lực khi chạy lại script. Đặt `JWT_SECRET_BASE64` trong `.env` để dùng khóa cố định, tối thiểu 32 byte ngẫu nhiên mã hóa Base64. Không dùng lại khóa của test.

## Supabase Storage

Trong Dashboard của đúng project: Storage → New bucket → tên `resumes`; giữ **Public bucket tắt**. Đặt giới hạn 10 MB và MIME `application/pdf`, `application/msword`, `application/vnd.openxmlformats-officedocument.wordprocessingml.document`. Không thêm policy cho tải công khai. Backend kiểm tra bucket private trước khi thao tác. Xem [Supabase private buckets](https://supabase.com/docs/guides/storage/buckets/fundamentals).

Thêm vào backend/.env (giữ nguyên credentials database hiện có):

```
SUPABASE_STORAGE_ENABLED=true
SUPABASE_URL=
SUPABASE_SERVICE_ROLE_KEY=
STORAGE_RECONCILE_ENABLED=true
```

URL là URL HTTPS của project. Key lấy từ Project Settings → API Keys, legacy `service_role` key. Chỉ đặt trong backend; không dùng biến `VITE_`, không commit `.env`. Key này có quyền cao và không được gửi tới trình duyệt. Ứng dụng kiểm tra quyền sở hữu bằng JWT JobConnect trước khi proxy file từ private bucket. Không truyền JWT JobConnect trực tiếp tới Supabase Storage.

Chỉ bật reconciliation sau khi kiểm tra đúng project và bucket. Reconciliation đối chiếu prefix riêng `jobconnect/` với `resumes.storage_key`; chỉ xóa đối tượng không có bản ghi và cũ hơn 24 giờ. Scan mặc định mỗi giờ, không xóa khi DB hoặc list storage lỗi, retry lại ở lần scan sau và ghi cảnh báo đã che dữ liệu. Không xóa file mới tải hoặc file ngoài prefix này. Migration và bảng mới không cần thiết.

Adapter chấp nhận cả URL project và URL API của cùng project; đường dẫn Storage luôn được giải quyết từ origin, tránh nối lặp `/rest/v1/storage/v1`. Thông tin kết nối đã lưu không bị sửa bởi việc chuẩn hóa này.

Kiểm thử Storage thật (chỉ khi được cho phép): đặt `JOBCONNECT_STORAGE_LIVE_TEST=true`, chạy Maven `-Dtest=SupabaseStorageLiveTest test`. Test dùng một PDF tạm với key UUID riêng, kiểm tra bucket private, upload/download đối chiếu byte, từ chối truy cập ẩn danh và xóa trong `finally`. Không truy cập database nghiệp vụ. Test này mặc định bị bỏ qua trong các lượt test thông thường.

Xóa CV: kiểm tra ownership, Application tham chiếu và CV mặc định; commit xóa metadata trước rồi xóa object. Thành công trả 200; storage lỗi trả 202; scan xử lý object còn lại. API dừng với 503 trước khi xóa metadata nếu private bucket chưa sẵn sàng. Upload thất bại sau khi ghi object sẽ thử dọn ngay, scan xử lý nếu retry này thất bại.

## Email

```
SMTP_HOST=
SMTP_PORT=587
SMTP_USERNAME=
SMTP_PASSWORD=
SMTP_FROM=
SMTP_AUTH=true
SMTP_STARTTLS=true
FRONTEND_URL=http://localhost:5173
```

Dùng SMTP credentials của dịch vụ gửi email bạn chọn. Khi chưa cấu hình, request xác minh trả 503. Token xác minh hết hạn sau 30 phút, ràng buộc email và token_version, có issuer riêng và không thể dùng làm Access Token. Không có email hay token xác minh nào được trả trong response hoặc ghi vào log của ứng dụng. Cần kiểm thử gửi và nhận thật sau khi có cấu hình SMTP.

## Frontend

Trong frontend: `npm.cmd install`, `npm.cmd run dev -- --host 127.0.0.1`. Truy cập http://localhost:5173; API tại http://localhost:8080/api/v1. Vite proxy `/api` về port 8080. `VITE_API_BASE_URL=/api/v1`; triển khai production cần reverse proxy `/api` hoặc URL backend và origin CORS tương ứng với `FRONTEND_URL`.

Các test mặc định dùng Mockito/MockMvc/HTTP mock. Bộ test opt-in `LocalSystemTest` khởi động PostgreSQL native tạm thời, Spring Boot và Chrome/Edge để kiểm tra xuyên suốt với frontend và file CV riêng trên Supabase Storage; không ghi vào database Supabase. Bật `JOBCONNECT_SYSTEM_TEST=true` để chạy sau khi `npm ci` trong frontend. Xem README gốc để biết lệnh và phạm vi đầy đủ.
