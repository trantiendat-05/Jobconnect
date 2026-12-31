# JobConnect

## 1. Overview

JobConnect là nền tảng tuyển dụng trực tuyến giúp ứng viên tìm việc, quản lý CV và theo dõi quá trình ứng tuyển; đồng thời hỗ trợ nhà tuyển dụng đăng tin và quản lý ứng viên.

Dự án tích hợp **Jobi AI Assistant**, trợ lý tìm việc bằng tiếng Việt sử dụng Gemini và RAG để khai thác dữ liệu tuyển dụng thực tế của JobConnect.

Dự án được xây dựng để thực hành Java Backend. Giao diện sử dụng màu Modern Royal Blue, hỗ trợ desktop và mobile. Phạm vi hiện tại chưa bao gồm triển khai Production.

## 2. Features

| Vai trò | Chức năng chính |
| --- | --- |
| Khách | Tìm kiếm, lọc và xem chi tiết việc làm; khám phá công ty, ngành nghề; đăng ký tài khoản ứng viên hoặc nhà tuyển dụng |
| Ứng viên | Quản lý hồ sơ, kỹ năng và CV; chọn CV mặc định; lưu việc làm; ứng tuyển, rút đơn; xem thông báo và cập nhật tài khoản |
| Nhà tuyển dụng | Quản lý hồ sơ và công ty của mình; đăng, sửa, đóng tin tuyển dụng; xem và xử lý đơn ứng tuyển; tải CV của ứng viên đã ứng tuyển vào tin thuộc công ty |
| Quản trị viên | Quản lý tài khoản, khóa/mở khóa người dùng; quản lý công ty, tin tuyển dụng, đơn ứng tuyển, danh mục ngành nghề và kỹ năng |

**Jobi AI Assistant dành cho ứng viên đã đăng nhập:**

- Tìm việc bằng ngôn ngữ tự nhiên và gợi ý theo kỹ năng, kinh nghiệm, hồ sơ khi được yêu cầu.
- Hỏi đáp về việc làm, công ty và so sánh các vị trí tuyển dụng.
- Tư vấn viết CV, chuẩn bị phỏng vấn, kỹ năng, lộ trình nghề nghiệp và mức lương trong phạm vi hỗ trợ.
- Hiển thị Job Card dẫn đến tin tuyển dụng thật, hỗ trợ câu hỏi tiếp nối và thay đổi tiêu chí tìm kiếm.
- Lưu, xem và xóa lịch sử hội thoại; hỗ trợ Markdown an toàn, sao chép câu trả lời và giao diện responsive.

**Các quy tắc quan trọng:**

- Mỗi tài khoản có một vai trò; mỗi nhà tuyển dụng chỉ sở hữu một công ty và phải tạo công ty trước khi đăng tin.
- Tin mới được công khai ngay với trạng thái `OPEN`; tin `CLOSED`, `HIDDEN` hoặc hết hạn không nhận đơn. Không mở lại tin đã đóng hoặc bị ẩn.
- Mỗi ứng viên chỉ ứng tuyển một lần cho mỗi việc làm và chỉ sử dụng CV của mình.
- Không xóa CV đang được đơn ứng tuyển tham chiếu; cần chọn CV mặc định khác trước khi xóa CV mặc định nếu vẫn còn CV khác.
- Khóa tài khoản sẽ tăng `token_version` và thu hồi Refresh Token. Mở khóa không làm JWT cũ hoạt động trở lại.

## 3. Tech Stack

| Thành phần | Công nghệ |
| --- | --- |
| Backend | Java 17, Spring Boot 3.5.16, Maven Wrapper |
| REST API | Spring Web, Jakarta Validation, Springdoc OpenAPI / Swagger UI |
| ORM | Spring Data JPA, Hibernate |
| Bảo mật | Spring Security, JWT, BCrypt, Refresh Token lưu dưới dạng hash |
| Database | PostgreSQL trên Supabase, Flyway |
| Lưu trữ CV | Supabase Storage, private bucket `resumes` |
| Jobi AI | Spring AI 1.1.8, Gemini Chat, Gemini Embedding, RAG |
| Vector Search | pgvector, vector 768 chiều, HNSW cosine index |
| Frontend | React 19, Vite 8, JavaScript, React Router, Fetch API, React Markdown, CSS variables |
| Kiểm thử | JUnit 5, Mockito, MockMvc, PostgreSQL cô lập và Playwright Core |

## 4. Architecture

```mermaid
flowchart LR
    Client[React Frontend] -->|REST API + JWT| Security[Spring Security]
    Security --> Controller[Controller + Validation]
    Controller --> Service[Service + Transaction + Ownership]
    Service --> Repository[Spring Data JPA / JDBC]
    Repository --> DB[(Supabase PostgreSQL)]
    Service --> Storage[Supabase Storage: private resumes]
    Service --> Jobi[Jobi AI: Intent + RAG + Guardrails]
    Jobi --> DB
    Jobi --> Gemini[Gemini API]
    Worker[Embedding Worker] --> DB
    Worker --> Gemini
```

**Kiến trúc ứng dụng**

Backend tổ chức theo từng nghiệp vụ. Controller tiếp nhận request, kiểm tra dữ liệu và trả DTO; Service xử lý nghiệp vụ, transaction và quyền sở hữu; Repository truy cập dữ liệu. Khóa dữ liệu được sử dụng ở các thao tác cần phối hợp đồng thời, như ứng tuyển và đóng tin.

Mỗi request được bảo vệ đều kiểm tra JWT, trạng thái tài khoản và `token_version` hiện tại trong database. CV chỉ được tải qua Backend sau khi kiểm tra quyền truy cập; khóa Supabase và Gemini không được đưa lên Frontend.

**Database**

- **15 bảng nghiệp vụ** trong schema `public`, được tạo bởi migration V1.
- **5 bảng AI** trong schema `jobi_ai`: `ai_conversations`, `ai_turns`, `ai_messages`, `ai_job_chunks`, `ai_index_tasks`, được tạo bởi migration V2.
- UUID được sinh tại Java; PostgreSQL quản lý PK, FK, UNIQUE, CHECK và index. Partial unique index bảo đảm mỗi ứng viên có tối đa một CV mặc định.
- Bảng lịch sử Flyway được quản lý riêng, không tính trong 20 bảng ứng dụng.

**Luồng hoạt động của Jobi**

1. Worker chuẩn hóa thông tin Job, Company, Category và Skill rồi tạo embedding tài liệu bằng Gemini.
2. Vector và metadata được lưu trong PostgreSQL. Fingerprint và hash giúp phát hiện nội dung thay đổi, tránh tạo embedding trùng lặp.
3. Câu hỏi được phân tích cùng ngữ cảnh hội thoại. Khi cần dữ liệu tuyển dụng, hệ thống kết hợp Semantic Search và bộ lọc SQL; Top-K mặc định là 5.
4. Kết quả được đối chiếu lại với dữ liệu hiện tại trước khi hiển thị Job Card. Chỉ đề xuất tin `OPEN`, còn hạn; không lấy ID hoặc thông tin tuyển dụng tự tạo từ văn bản LLM.
5. Khi Semantic Search không khả dụng, hệ thống có SQL fallback. Câu hỏi không cần truy xuất dữ liệu có thể bỏ qua RAG.

Jobi sử dụng mô hình có sẵn, **không train hoặc fine-tune riêng**. Lịch sử hội thoại được giữ 30 ngày; giới hạn mặc định là 20 câu hỏi/ngày/ứng viên. Worker có hàng đợi bền vững, retry và kiểm soát quota; cần duy trì Backend hoạt động để tiếp tục xử lý tự động.

Gemini Free Tier có thể chậm, hết quota hoặc gặp lỗi. Độ phủ Vector Index không đồng nghĩa mọi câu trả lời đều chính xác hoặc hệ thống đã sẵn sàng Production.

Tài liệu chi tiết: [SRS](docs/SRS.md), [Use Case](docs/USE_CASE.md), [ERD nghiệp vụ](docs/ERD.md), [Database Design](docs/DATABASE_DESIGN.md), [API Design](docs/API_DESIGN.md), [AI Design](docs/AI_DESIGN.md) và [đánh giá AI](docs/AI_EVALUATION.md).

## 5. Installation

**Yêu cầu môi trường**

- JDK 17 và biến `JAVA_HOME` được cấu hình đúng.
- Node.js 20.19+ thuộc nhánh 20.x hoặc Node.js 22.12+; npm.
- PostgreSQL Supabase đã có schema phù hợp với V1/V2 và extension pgvector khi sử dụng Jobi.
- Private bucket `resumes` và Gemini API Key nếu sử dụng các chức năng tương ứng.
- Không cần cài Maven toàn máy vì dự án có Maven Wrapper.

**Cấu trúc thư mục**

```text
JobConnect/
├── docs/       # Tài liệu yêu cầu, thiết kế và đánh giá
├── backend/    # Spring Boot, REST API, Security, Storage và Jobi AI
├── frontend/   # React, giao diện công khai, Dashboard và chatbot
└── README.md
```

**Bước 1: Cấu hình Backend**

Từ thư mục gốc, tạo `.env` từ file mẫu nếu chưa tồn tại. Không ghi đè `.env` đang sử dụng.

```powershell
if (-not (Test-Path backend/.env)) {
    Copy-Item backend/.env.example backend/.env
}
```

Điền các biến sau trong `backend/.env` bằng cấu hình riêng:

| Biến môi trường | Ý nghĩa |
| --- | --- |
| `SUPABASE_DB_URL` | URL kết nối PostgreSQL dạng JDBC, kèm cấu hình TLS phù hợp |
| `SUPABASE_DB_USERNAME`, `SUPABASE_DB_PASSWORD` | Thông tin đăng nhập database |
| `JWT_SECRET_BASE64` | Khóa ngẫu nhiên an toàn, tối thiểu 32 byte trước khi mã hóa Base64 |
| `FRONTEND_URL` | Origin Frontend được phép truy cập; mặc định `http://localhost:5173` |
| `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY` | Thông tin kết nối Storage, chỉ lưu ở Backend |
| `SUPABASE_STORAGE_ENABLED` | Đặt `true` để bật Supabase Storage |
| `STORAGE_RECONCILE_ENABLED` | Đặt `true` để bật xử lý file mồ côi và hỗ trợ ghi file an toàn |
| `FLYWAY_ENABLED` | Giữ `false` với database demo đã áp dụng migration |

Bucket `resumes` phải là **private**, hỗ trợ PDF/DOC/DOCX và giới hạn 10 MB. Không đưa credentials vào Git hoặc biến `VITE_`. Không cần cấu hình SMTP hay xác minh email cho bản demo local.

**Bước 2: Bật Jobi AI khi cần**

Sau khi database đã có V2, cấu hình thêm trong `backend/.env`:

```dotenv
JOBI_AI_ENABLED=true
GEMINI_API_KEY=
GEMINI_FREE_TIER_CONFIRMED=true
GEMINI_CHAT_MODEL=gemini-3.5-flash-lite
GEMINI_EMBEDDING_MODEL=gemini-embedding-001
JOBI_EMBEDDING_DIMENSIONS=768
JOBI_INDEXER_ENABLED=true
JOBI_TURNS_PER_DAY=20
JOBI_RETRIEVAL_TOP_K=5
JOBI_DOCUMENT_CALLS_PER_DAY=15
JOBI_EMBEDDING_CALLS_PER_DAY=20
JOBI_CHAT_CALLS_PER_DAY=40
JOBI_PROVIDER_CALLS_PER_MINUTE=5
```

Điền `GEMINI_API_KEY` riêng trong `.env`. Chỉ đặt `GEMINI_FREE_TIER_CONFIRMED=true` sau khi xác nhận project chứa key chưa bật billing. Các tên model trên phản ánh cấu hình repository; khả năng sử dụng thực tế phụ thuộc nhà cung cấp.

Hạn mức embedding 20 lượt/ngày được dùng chung cho document và query; document có giới hạn riêng 15 lượt/ngày. Ngân sách nội bộ reset lúc 00:00 UTC, tương đương 07:00 giờ Việt Nam; quota của Gemini có thể khác. Không tự tăng quota hoặc bật billing để xử lý hàng đợi.

Nếu chưa dùng AI, giữ `JOBI_AI_ENABLED=false` và `JOBI_INDEXER_ENABLED=false` như file mẫu.

**Bước 3: Khởi động Backend**

Chạy trong PowerShell từ thư mục gốc:

```powershell
cd backend
.\mvnw.cmd -B -DskipTests clean compile
powershell -ExecutionPolicy Bypass -File tools/start-local.ps1
```

Launcher chạy từ thư mục `backend` để đọc `.env`, giữ Flyway tắt và Hibernate ở `ddl-auto=validate`. Database demo hiện tại đã áp dụng V1/V2: không chạy lại migration, sửa migration đã áp dụng hoặc bật tự tạo schema. Với database mới, cần chuẩn bị và rà soát migration riêng trước khi khởi động.

**Bước 4: Khởi động Frontend**

Mở terminal khác tại thư mục gốc:

```powershell
cd frontend
if (-not (Test-Path .env)) {
    Copy-Item .env.example .env
}
npm.cmd ci
npm.cmd run dev -- --host 127.0.0.1
```

Frontend sử dụng `VITE_API_BASE_URL=/api/v1`; Vite proxy đến Backend tại `http://localhost:8080`. Mở website bằng `localhost` để thống nhất với `FRONTEND_URL` mặc định. API client hiện có tự xử lý JWT refresh và route theo vai trò.

| Thành phần | Địa chỉ |
| --- | --- |
| Website | http://localhost:5173 |
| Backend API | http://localhost:8080/api/v1 |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |

Trong Swagger, đăng nhập qua API `/api/v1/auth/login`, chọn **Authorize** và nhập Access Token không kèm tiền tố `Bearer`. Tài khoản demo xem tại [DEMO_ACCOUNTS.md](docs/DEMO_ACCOUNTS.md); chỉ sử dụng trên môi trường local. Đăng nhập bằng ứng viên để mở widget Jobi.

**Kiểm tra build và test khi cần**

```powershell
# Tại backend/
.\mvnw.cmd -B test

# Tại frontend/
npm.cmd run build
npm.cmd run test:jobi
```

Các bài kiểm thử trình duyệt Jobi cần Frontend đang chạy và Chrome cài trên máy; có thể chỉ định trình duyệt tương thích bằng `CHROME_PATH`. Bộ test này dùng API cô lập để tiết kiệm quota. Các bài live test là opt-in, có thể gọi dịch vụ thật; không tự chạy chúng hoặc seed lại dữ liệu khi chỉ cần khởi động demo.
