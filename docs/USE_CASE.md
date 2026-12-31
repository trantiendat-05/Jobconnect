# Use Case – JobConnect

## 1. Actor

| Actor | Mô tả |
|---|---|
| Guest | Người chưa xác thực; xem dữ liệu công khai, đăng ký/đăng nhập. |
| Candidate | Ứng viên đã xác thực; quản lý hồ sơ/CV, lưu tin và ứng tuyển. |
| Employer | Nhà tuyển dụng đã xác thực; quản lý công ty, tin và đơn thuộc công ty mình. |
| Admin | Quản trị viên; quản lý toàn hệ thống. |
| JobConnect | Tác nhân hệ thống; tạo thông báo và áp dụng điều kiện hết hạn Job theo thời điểm. Job hết hạn khi `expires_at <= now()`; không cần đổi trạng thái thành EXPIRED. |

## 2. Danh sách Use Case

| ID | Use Case | Actor chính |
|---|---|---|
| UC-01 | Đăng ký Candidate | Guest |
| UC-02 | Đăng ký Employer | Guest |
| UC-03 | Đăng ký, đăng nhập / làm mới / đăng xuất và quản lý tài khoản | Guest, Candidate, Employer, Admin |
| UC-04 | Xem và tìm kiếm việc làm công khai | Guest, Candidate, Employer |
| UC-05 | Xem chi tiết công ty/tin | Guest, Candidate, Employer |
| UC-06 | Cập nhật hồ sơ Candidate | Candidate |
| UC-07 | Quản lý CV | Candidate |
| UC-08 | Quản lý kỹ năng Candidate | Candidate |
| UC-09 | Lưu / bỏ lưu việc làm | Candidate |
| UC-10 | Ứng tuyển việc làm | Candidate |
| UC-11 | Xem đơn ứng tuyển của mình | Candidate |
| UC-12 | Tạo/cập nhật công ty | Employer |
| UC-13 | Đăng tin tuyển dụng | Employer |
| UC-14 | Sửa/đóng tin tuyển dụng | Employer |
| UC-15 | Xem và xử lý đơn ứng tuyển | Employer |
| UC-16 | Xem/đánh dấu thông báo | Candidate, Employer, Admin |
| UC-17 | Quản trị tài khoản (bao gồm khóa/mở khóa), danh mục, kỹ năng, công ty, tin | Admin |

## 3. Luồng nghiệp vụ quan trọng

### UC-01/UC-02 – Đăng ký theo vai trò

**Điều kiện trước:** Guest chưa đăng nhập.

**Luồng chính:** (1) Chọn Candidate hoặc Employer; (2) nhập thông tin bắt buộc; (3) hệ thống kiểm tra dữ liệu và email chưa được dùng; (4) tạo Users với đúng role và profile tương ứng; (5) trả kết quả đăng ký.

**Ngoại lệ:** dữ liệu không hợp lệ → trả lỗi trường; email đã tồn tại → từ chối; role không thuộc hai lựa chọn đăng ký → từ chối. Tạo user và profile phải nhất quán trong cùng giao dịch.

### UC-03 – Xác thực và quản lý tài khoản

**Điều kiện trước:** Guest đăng nhập bằng thông tin tài khoản; người dùng đã xác thực mới có thể cập nhật email/mật khẩu hoặc đăng xuất.

**Luồng chính:** (1) Khi đăng nhập hợp lệ, hệ thống kiểm tra `Users.is_active=true`, cập nhật thông tin đăng nhập và phát access token có `token_version` hiện tại cùng refresh token; (2) khi refresh, kiểm tra tài khoản đang hoạt động và refresh token còn hiệu lực/chưa bị thu hồi; (3) khi đổi email hoặc mật khẩu, người dùng chỉ sửa thông tin tài khoản của mình, không sửa role hoặc trạng thái; (4) đăng xuất thu hồi refresh token hiện hành.

**Khóa/mở khóa do Admin:** Admin đặt tài khoản đang hoạt động thành `is_active=false`; hệ thống tăng `token_version` lên 1 và thu hồi tất cả refresh token chưa thu hồi. Khi mở khóa, chỉ đặt `is_active=true`, không giảm/reset version và không khôi phục refresh token. Người dùng phải đăng nhập lại. Mỗi request được bảo vệ xác minh user còn hoạt động và version trong JWT bằng version DB hiện tại.

**Ngoại lệ:** sai thông tin xác thực, tài khoản khóa, token sai/hết hạn/bị thu hồi hoặc version không khớp → `401`; đã xác thực nhưng không đủ quyền → `403`; email đã tồn tại hoặc xung đột → `409`; đầu vào sai → `400`. Email vẫn tồn tại trong Users khi tài khoản khóa nên không thể đăng ký lại email đó.

### UC-10 – Ứng tuyển

**Điều kiện trước:** Candidate đã đăng nhập, có CV thuộc sở hữu của mình; Job tồn tại, `status=OPEN` và `expires_at > now()`.

**Luồng chính:** (1) Candidate gửi job, resume và cover letter nếu có; (2) server xác định Candidate từ token; (3) kiểm tra Job đang OPEN, chưa hết hạn và CV thuộc Candidate; (4) kiểm tra Candidate chưa ứng tuyển Job; (5) tạo Application ở trạng thái `PENDING`; (6) trả đơn vừa tạo.

**Ngoại lệ:** chưa xác thực hoặc token không hợp lệ → 401; đã xác thực nhưng không phải Candidate → 403; Job không tồn tại → 404; Job CLOSED/HIDDEN/hết hạn → 409; CV không thuộc Candidate → 403 (hoặc 404 nếu endpoint che ownership); đã ứng tuyển → 409; dữ liệu đầu vào sai → 400. UNIQUE(candidate_id, job_id) bảo vệ khi gửi đồng thời.

### UC-11 – Xem và rút đơn ứng tuyển

Candidate xem các Application của mình. Candidate chỉ rút đơn thuộc mình từ `PENDING` hoặc `REVIEWING`, chuyển sang `WITHDRAWN`. Các trạng thái `ACCEPTED`, `REJECTED`, `WITHDRAWN` là cuối; không có chuyển tiếp từ các trạng thái này. Đơn không thuộc Candidate bị từ chối `403` hoặc che bằng `404`; trạng thái nguồn không hợp lệ trả `409`.

### UC-07 – Quản lý CV (điều kiện xóa)

Candidate chỉ xem, cập nhật, tải và xóa CV thuộc mình. Xóa CV đang được Applications tham chiếu bị từ chối `409`. Nếu CV mặc định và còn CV khác, Candidate phải đặt CV khác làm mặc định trước; nếu đây là CV cuối cùng, được xóa CV mặc định. Khi xóa hợp lệ, hệ thống xóa bản ghi Resume và file storage. Lỗi xóa storage sau khi xóa DB được xử lý bằng retry bền vững hoặc reconciliation scan idempotent; trả `202` khi file còn chờ dọn. Provider/cơ chế triển khai cụ thể vẫn cần xác nhận.

### UC-12 – Tạo công ty

**Điều kiện trước:** Employer đã đăng nhập.

**Luồng chính:** (1) nhập thông tin công ty; (2) server lấy owner từ token; (3) kiểm tra Employer chưa sở hữu công ty; (4) tạo Companies với owner_id của Employer; (5) trả thông tin công ty.

**Ngoại lệ:** role sai → 403; Employer đã có công ty → 409; gửi owner_id khác → bỏ qua/từ chối, không cho mạo danh; dữ liệu không hợp lệ → 400.

### UC-13 – Đăng tin

**Điều kiện trước:** Employer đã đăng nhập và sở hữu công ty.

**Luồng chính:** (1) nhập nội dung, category và skills; (2) server xác định công ty thuộc Employer; (3) kiểm tra category/skills và thời hạn; (4) tạo Jobs cùng JobSkills; (5) trả tin ở trạng thái `OPEN`, công khai ngay.

**Ngoại lệ:** chưa có công ty → 409; company không thuộc Employer → 403 hoặc 404 nếu che ownership; category không tồn tại/không hoạt động → 400; nội dung không hợp lệ → 400. Không có bước chờ Admin duyệt.

### UC-14 – Sửa/đóng tin

**Điều kiện trước:** Employer đã đăng nhập.

**Luồng chính:** (1) Employer yêu cầu Job; (2) server kiểm tra Job thuộc Company của Employer; (3) Employer cập nhật nội dung (không gửi trường status) hoặc đóng Job OPEN sang `CLOSED`; (4) trả kết quả. Admin có thể ẩn Job OPEN toàn hệ thống sang `HIDDEN`. Tin mới đăng ở trạng thái `OPEN` và công khai ngay. Job có ba trạng thái `OPEN`, `CLOSED`, `HIDDEN`; không có trạng thái EXPIRED. Hết hạn xác định bằng `expires_at <= now()`. Không tự động mở lại Job CLOSED/HIDDEN.

**Ngoại lệ:** tin không tồn tại → 404; tin ngoài quyền → 403 hoặc 404 nếu che ownership; trạng thái nguồn không cho phép đóng/chỉnh → 409; dữ liệu sai → 400. Tin hết hạn không nhận ứng tuyển kể cả khi trạng thái chưa được cập nhật. Không có luồng mở lại Job CLOSED/HIDDEN.

### UC-15 – Employer xử lý đơn

**Điều kiện trước:** Employer đã đăng nhập.

**Luồng chính:** Employer xem đơn và CV thuộc Job của Company mình; server kiểm tra ownership qua Application → Job → Company. Application được tạo ở `PENDING`. Employer chuyển `PENDING → REVIEWING`, `PENDING → ACCEPTED`, `PENDING → REJECTED`, `REVIEWING → ACCEPTED` hoặc `REVIEWING → REJECTED`. Candidate, không phải Employer, có thể chuyển đơn của mình `PENDING/REVIEWING → WITHDRAWN`. `ACCEPTED`, `REJECTED`, `WITHDRAWN` là cuối.

**Ngoại lệ:** đơn ngoài Company của Employer → 403 hoặc 404 nếu che ownership; trạng thái chuyển không hợp lệ, gồm mọi chuyển tiếp từ trạng thái cuối → 409; đơn không tồn tại → 404. User chưa xác thực/token sai hoặc hết hạn → 401; đầu vào sai → 400.

## 4. Ghi chú

HTTP status chung: `400` đầu vào không hợp lệ; `401` chưa xác thực hoặc access/refresh token không hợp lệ, hết hạn, bị thu hồi, tài khoản khóa hoặc token_version không khớp; `403` đã xác thực nhưng không đủ quyền; `404` tài nguyên không tồn tại hoặc ownership được che; `409` xung đột dữ liệu/trạng thái. Các trạng thái và luồng Application/Job đã thống nhất theo API/Database Design. Storage provider/retry cụ thể, cách tạo Admin, giới hạn tải tệp và một số enum vẫn chưa được quyết định. Không có chuyển Job sang trạng thái EXPIRED.
