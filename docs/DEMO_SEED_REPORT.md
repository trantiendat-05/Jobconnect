# Kết quả seed demo JobConnect

Ngày thực hiện: **25/12/2026**, trên PostgreSQL Supabase đang được cấu hình trong `backend/.env`, theo quyền thêm dữ liệu demo được người dùng cấp riêng cho lần thực hiện này.

## Số lượng kiểm tra sau commit

Các bảng nghiệp vụ được seed đều có **0 bản ghi trước lần seed đầu**; ba Role đã tồn tại được kiểm tra và giữ nguyên. Không cần tái sử dụng danh mục/kỹ năng từ dữ liệu trước.

| Dữ liệu | Yêu cầu | Đã tạo lần đầu | Tổng thực tế sau seed |
|---|---:|---:|---:|
| Admin | 1 | 1 | 1 |
| Employer | 15 | 15 | 15 |
| Candidate | 30 | 30 | 30 |
| Users, tổng ba role | 46 | 46 | 46 |
| Hồ sơ Employer | 15 | 15 | 15 |
| Hồ sơ Candidate | 30 | 30 | 30 |
| Công ty | 15 | 15 | 15 |
| Danh mục | 12 | 12 | 12 |
| Kỹ năng | 40 | 40 | 40 |
| Tin tuyển dụng | 100 | 100 | 100 |
| Đơn ứng tuyển | 60 | 60 | 60 |
| Việc đã lưu | 50 | 50 | 50 |
| Thông báo | 80 | 80 | 80 |
| CV có PDF trong private Storage | 10 | 10 | 10 |
| Liên kết Job–Skill | — | 300 | 300 |
| Liên kết Candidate–Skill | — | 90 | 90 |

Role giữ nguyên: `CANDIDATE=1`, `EMPLOYER=2`, `ADMIN=3`. Kiểm tra 46 tài khoản demo đều có password hash đúng định dạng BCrypt; đăng nhập qua Backend xác nhận mật khẩu demo của ba tài khoản đại diện dùng được.

## Trạng thái

- Job: **80 OPEN**, **12 CLOSED**, **8 HIDDEN**. Trong 80 OPEN có **10 đã hết hạn**, nên API công khai trả **70 tin** ở thời điểm xác minh. Không có trạng thái EXPIRED.
- Application: **12 PENDING**, **12 REVIEWING**, **12 ACCEPTED**, **12 REJECTED**, **12 WITHDRAWN**.
- Mỗi đơn dùng CV của đúng Candidate. Ngày nộp nằm sau ngày đăng và trước hạn tin; tài khoản/hồ sơ/CV có thời điểm tạo trước ngày nộp đơn.
- 10 Candidate đầu mỗi người có một CV và sáu đơn. 20 Candidate còn lại có hồ sơ/kỹ năng và có thể upload CV khi demo.
- Nội dung tiếng Việt có ngành nghề, cấp bậc Intern/Fresher/Junior/Senior, lương VND, mô tả/yêu cầu/quyền lợi và địa điểm đa dạng.

## Kiểm tra đã thực hiện

- Preflight: schema hiện hữu truy cập được, Role đúng ID/code, không có xung đột định danh seed, bucket `resumes` là private.
- Thực thi seed bằng JDBC transaction, chỉ INSERT, không UPDATE/DELETE, không DDL và không chạy Flyway.
- Đối chiếu lại số lượng bản ghi sau commit và kiểm tra liên kết Job → Company.owner, Application → Candidate → Resume cùng thời gian nhận đơn.
- Kiểm tra 10 object tải xuống được, có header PDF và kích thước bằng `resumes.file_size_bytes`. Trong lần upload đầu, đối chiếu từng byte file tải lại với file đã gửi.
- **Chạy lại `-Apply` lần thứ hai: tất cả 13 nhóm bảng đều thêm 0 bản ghi.** Tổng số không tăng, file đã có không bị upload đè.
- API thật trên localhost trả 70 Job công khai và 15 Company; website hiển thị dữ liệu từ API.
- Đăng nhập đại diện Admin/Employer/Candidate qua UI và kiểm tra các trang hồ sơ, công ty, tin, đơn, thông báo, kỹ năng/CV tương ứng. Candidate đại diện tải CV qua endpoint được bảo vệ của Backend.
- Công cụ kiểm tra đăng nhập gọi logout để thu hồi refresh token của lượt kiểm tra hoàn tất. Các lần đăng nhập có thể tạo thêm RefreshTokens và cập nhật `last_login_at` của chính tài khoản demo theo nghiệp vụ hiện hành; đây không phải các bảng dữ liệu seed bị nhân đôi.

## Công cụ và bằng chứng

- Lệnh chạy: `backend/tools/seed-demo.ps1 -Apply`.
- Đối chiếu chỉ đọc: `backend/tools/seed-demo.ps1 -VerifyOnly`.
- Source công cụ riêng: `backend/tools/demo/`; không được Spring Boot tự phát hiện hoặc tự chạy lúc khởi động.
- Báo cáo số đếm lần đầu: `backend/.demo-seed/report-first.json`.
- Báo cáo sau chạy lại: `backend/.demo-seed/report.json`.
- Kết quả kiểm tra UI/API: `backend/.demo-seed/api-checks.json`.
- Các PDF/cache và ảnh xác minh website ở `backend/.demo-seed/`, đã Git ignore; credentials Supabase không được ghi vào những báo cáo này.
- Tài khoản đăng nhập: [DEMO_ACCOUNTS.md](DEMO_ACCOUNTS.md).

Không phát sinh lỗi dữ liệu hoặc constraint còn tồn tại sau seed và đối chiếu. Không xóa/ghi đè dữ liệu có trước; không sửa Entity, Service, migration, schema hoặc credentials Supabase.

Kết quả phản ánh trạng thái ngay sau seed. Khi dùng các tài khoản để demo, số đếm/trạng thái có thể thay đổi do thao tác nghiệp vụ; seed chạy lại sẽ giữ những thay đổi đó thay vì đặt lại dữ liệu.
