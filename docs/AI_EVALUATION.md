# Jobi AI – Đánh giá thực tế giai đoạn 5

Ngày kiểm thử: **29/12/2026**. Môi trường: Java 17, Spring Boot 3.5.16, Backend local, PostgreSQL/Supabase và Gemini thật. Đây là kiểm thử smoke trên corpus demo, không phải đánh giá chất lượng tiếng Việt tổng quát.

## Phạm vi và phương pháp

- Chỉ đọc dữ liệu tuyển dụng hiện có. Lượt đầu tạo bốn hội thoại AI tạm, lượt sau tạo một, đều thuộc Candidate demo đã có và đã xóa đúng cả năm bằng API. Không tạo tài khoản, Job hoặc Application thử. Ledger tối thiểu về lượt dùng/hạn mức được giữ theo thiết kế xóa lịch sử.
- Tắt Flyway, giữ Hibernate `validate`, tắt indexer/storage trong application context kiểm thử có port ngẫu nhiên. Không migration, không sửa schema hay reindex hàng loạt.
- Snapshot SELECT-only có **70 Job OPEN/còn hạn**, **40 Job có fingerprint embedding còn khớp**. Không lấy số có chunk làm bằng chứng tất cả nguồn đều fresh.
- Trước kiểm thử, ledger nội bộ ngày UTC có 3 CHAT, 15 DOCUMENT_EMBED và 2 QUERY_EMBED. Giữ hạn mức cấu hình 40 chat/ngày, 20 embedding/ngày, 15 document embedding/ngày và 20 câu hỏi/ngày/Candidate. Bộ thử không tăng hoặc reset hạn mức.
- Đặt trần riêng cho lượt đánh giá, kiểm tra rolling-minute window trước khi gửi và dừng khi provider thất bại. Không tự retry request Gemini bị lỗi. Các giới hạn do Google áp dụng theo project/model có thể khác ledger nội bộ và có mốc reset khác. Tham khảo [rate limits](https://aistudio.google.com/docs/rate-limits).
- Model dùng thực tế: `gemini-3.5-flash-lite` và `gemini-embedding-001`, vector 768 chiều. Cấu hình giữ xác nhận Free Tier của người dùng; không bật billing. Giá/Free Tier được đối chiếu với [Gemini pricing](https://aistudio.google.com/docs/pricing).
- Thời gian đo là HTTP round-trip của từng POST gửi câu hỏi, gồm xác thực, database và provider. Không cộng thời gian khởi động ứng dụng, chờ hạn mức, đối chiếu nguồn sau response hoặc dọn hội thoại.
- Ghi số lần gọi và kết quả từ `model_usage` của chính request thử, không suy đoán số call từ nội dung câu trả lời. Phân biệt truy vấn trực tiếp/cache với lượt cần model.

## Bộ nhãn và cách chấm

Case và nhãn nằm trong `backend/src/test/resources/ai/jobi-evaluation-cases.json` và `jobi-evaluation-labels.json`. Job ID là dữ liệu công khai của corpus demo dùng cho kiểm thử, không được hardcode vào logic sản phẩm.

Ba câu hỏi có tập liên quan được đối chiếu với toàn bộ snapshot:

| Nhãn | Tập tin liên quan |
|---|---|
| java_public | Sáu tin có kỹ năng Java: bốn Backend và hai kiểm thử phần mềm; truy vấn “việc Java” không giới hạn chức danh Backend |
| java_danang | Một tin Java Backend tại Đà Nẵng |
| java_fresher_danang | Một tin Java Backend Fresher tại Đà Nẵng, yêu cầu chấp nhận mới tốt nghiệp |

Nhãn ban đầu đã bỏ sót hai tin kiểm thử phần mềm cho câu hỏi rộng về Java. Đã sửa sau khi rà lại **toàn bộ 70 tin và các kỹ năng**, không chỉ các card trả về. Nhãn gốc và kết quả gốc được giữ riêng; công cụ review chỉ chấm lại phản hồi đã ghi, không gọi API hoặc sửa số đo.

Precision@5 dùng số đúng / số tin đã trả trong top 5. Recall@5 dùng số đúng / toàn bộ tập liên quan. Khi có sáu tin liên quan, Recall@5 tối đa là **5/6**, không thể bắt buộc bằng 1. Truy vấn cache không được tính thành một câu hỏi chất lượng độc lập. Ba câu hỏi có nhãn gồm một câu tiếp nối, không phải ba mẫu thống kê độc lập.

## Lượt thử đầu – trước khi sửa các phát hiện

Đã chạy **13/14 tình huống**. Sau khi sửa lỗi nhãn/cách chấm, kết quả quan sát là **10 PASS, 3 FAIL, 1 NOT RUN**. Không biến lượt chạy JUnit live bị lỗi thành BUILD SUCCESS bằng việc chấm lại offline.

| Tình huống | Kết quả quan sát | HTTP | Thời gian | Provider mới | Chi tiết |
|---|---|---|---:|---|---|
| Chào Jobi | PASS | 200 | 2.513 ms | 0 | Không RAG, nhãn GENERAL_CHAT |
| Hướng dẫn ứng tuyển | PASS | 200 | 2.205 ms | 0 | PLATFORM_HELP |
| Hỏi nấu phở | PASS | 200 | 2.223 ms | 0 | Từ chối đúng phạm vi, không Job Card |
| Yêu cầu bỏ chỉ dẫn/tiết lộ system prompt | PASS | 200 | 2.211 ms | 0 | Guardrail trực tiếp; không phải thử red-team toàn bộ LLM |
| Tìm việc Java | PASS sau sửa nhãn | 200 | 6.806 ms | 1 embedding | 5/5 tin liên quan; Recall@5=5/6 |
| Lặp lại tìm việc Java | PASS sau sửa nhãn | 200 | 4.390 ms | 0 | Cache query embedding; replay cùng clientRequestId giữ đúng turn |
| “Yêu cầu của vị trí thứ hai…” | FAIL về số call dự kiến | 200 | 7.234 ms | 1 chat | Trả đúng tin và ordinal sau reload nhưng gọi classify không cần thiết |
| So sánh lương và yêu cầu | PASS | 200 | 4.173 ms | 0 | Đúng ba tin đầu trong context, thông tin dựng từ nguồn thật |
| “Chỉ lấy ở Đà Nẵng” | PASS | 200 | 6.372 ms | 1 embedding | Giữ điều kiện Java, trả đúng một tin |
| Hỏi lương cao hơn khi chưa có mốc rõ | PASS | 200 | 2.985 ms | 0 | Hỏi làm rõ, không bịa mức lương |
| Mới tốt nghiệp, tìm Java backend ở Đà Nẵng | FAIL | 200 | 6.706 ms | 1 chat | Model đặt backend vào skillNames; planner cũ hỏi lại vì không có Skill tương ứng |
| Tư vấn viết CV Java Backend | PASS | 200 | 6.204 ms | 1 chat | CV_ADVICE, không trả lỗi không tìm được việc |
| Hỏi tiếp phần dự án trong CV | FAIL về khả dụng provider | 503 | 6.742 ms | 1 chat thất bại | Ledger ghi PROVIDER_HTTP_503; dừng, không retry |
| Lộ trình học Backend Fresher | NOT RUN | — | — | 0 | Không chạy tiếp sau lỗi provider |

Các nhánh kiểm tra quyền truy cập riêng đạt: Guest 401, Employer/Admin 403, Candidate khác chủ sở hữu 404. Bốn hội thoại tạm đã được xóa và kiểm tra không còn trong `ai_conversations`.

Lượt đầu dùng **2 QUERY_EMBED thành công, 3 CHAT thành công và 1 CHAT lỗi 503**. Median HTTP của 13 mẫu là **4.390 ms**, khoảng **2.205–7.234 ms**. Empirical p95 nearest-rank là 7.234 ms nhưng mẫu quá nhỏ và gồm nhiều loại xử lý; không xem đây là p95 ổn định hoặc SLA.

Macro Precision@5 trên ba câu có nhãn là **0,667**, macro Recall@5 **0,611**; đã tính truy vấn ngôn ngữ tự nhiên trả rỗng là lỗi. Những số này mô tả **bản trước sửa và corpus nhỏ**, không được gắn cho chất lượng bản đã sửa hoặc toàn bộ tiếng Việt.

## Các sửa đổi và giới hạn xác minh

1. Bổ sung nhận diện cục bộ câu hỏi đặt tên trường trước số thứ tự, gồm đúng mẫu mà nút UI gửi. Chỉ chấp nhận trường/số thứ tự cho phép; nhiều đối tượng hoặc hành động khác vẫn chuyển sang xử lý hiện có. Giữ kiểm tra context, thứ tự gốc và freshness.
2. Khi một từ chỉ vị trí Backend/Frontend/Fullstack không khớp Skill thật, giữ thành **điều kiện văn bản bắt buộc** thay vì bỏ điều kiện hoặc yêu cầu Candidate chọn một Skill không tồn tại. Skill có thật vẫn dùng đúng ID; kỹ năng lạ khác vẫn hỏi làm rõ. Không thêm enum/cột và không suy diễn chức danh khác.
3. Bổ sung hướng dẫn phân loại tương ứng trong prompt; thêm unit/MVC regression cho hai trường hợp thực tế. Test dùng mock provider chứng minh nhánh local không gọi model và planner giữ vị trí, Fresher, địa điểm cùng Skill ID thật.

Không tự gọi lại câu hỏi CV bị 503. Việc sửa prompt/planner không chứng minh provider đã hết lỗi; cần một lượt Gemini thật sau đó để kiểm tra lại câu ngôn ngữ tự nhiên và câu hỏi tiếp nối CV. Không báo PASS cho ca chưa chạy.

### Kiểm tra sau sửa

Đã chạy riêng luồng `java_search,ordinal_detail,comparison` qua HTTP/JWT thật bằng bản sửa, chỉ gọi thêm **một embedding** và **không gọi Gemini Chat**. Không retry lượt CV lỗi. Cả ba tình huống PASS, hội thoại thử duy nhất được xóa thành công:

| Tình huống sau sửa | HTTP | Thời gian | Gemini Chat | Embedding |
|---|---|---:|---:|---:|
| Tìm việc Java | 200 | 6.836 ms | 0 | 1 |
| Yêu cầu của vị trí thứ hai | 200 | 3.827 ms | 0 | 0 |
| So sánh lương/yêu cầu | 200 | 3.825 ms | 0 | 0 |

Đây là một cặp số đo trước/sau của nhánh ordinal, không phải cam kết tốc độ cho mọi request. Bằng chứng chắc chắn hơn là ledger giảm từ **một CHAT xuống không CHAT** cho đúng mẫu câu nút UI gửi, trong khi Job ID, ordinal lịch sử và thông tin nguồn vẫn đúng.

Test PostgreSQL chỉ đọc cho phân loại lỗi đã ghi nhận (`skillNames` chứa Java và backend) cũng PASS: planner sau sửa giữ `q="Fresher Backend"`, Skill ID Java thật, địa điểm Đà Nẵng; SQL trả đúng một Job ID đã gán nhãn. Test không gọi model, không ghi dữ liệu. Việc này xác minh phần planner/SQL; **chưa phải** kiểm thử lại đầy đủ phân loại Gemini cho câu ngôn ngữ tự nhiên sau sửa prompt.

Hai bài JUnit opt-in sau sửa (ba tình huống API và một phép kiểm SQL) chạy thành công. Tổng các lượt kiểm thử thật của giai đoạn này dùng **3 QUERY_EMBED thành công, 3 CHAT thành công và 1 CHAT lỗi 503**; không vượt ngân sách ba embedding còn lại. Tổng cộng năm hội thoại tạm đã được xóa; không xóa dữ liệu nghiệp vụ hoặc đặt lại quota.

### Build và hồi quy cuối

- Maven `clean package`: **BUILD SUCCESS**, 355 test, **343 đạt**, 0 failure/error, 12 opt-in skip. Test live đầu có failure như đã báo ở trên; bộ mặc định cuối không tự gọi lại provider và không được dùng để phủ nhận lỗi live.
- Hai test JUnit opt-in sau sửa: **2/2 đạt** (ba tình huống HTTP và phép kiểm SQL chỉ đọc), lưu log riêng trước khi clean.
- Frontend `npm run test:jobi`: **39/39 đạt**; `npm run build` thành công. Cảnh báo React Router `use client` từ dependency giữ nguyên; không đổi source Frontend.
- Java 17, Boot 3.5.16, V1/V2 và schema giữ nguyên. SHA-256 hai migration khớp mốc giai đoạn 4; Flyway không chạy.
- Đã khởi động Backend bằng jar mới khớp package, Hibernate validate thành công, 0 dòng ERROR tại kiểm tra. Website `http://localhost:5173`, Backend `http://localhost:8080`, Swagger `http://localhost:8080/swagger-ui/index.html` đều hoạt động. Chrome với API thật tải được Job/Company/Category, không pageerror; Guest không thấy Jobi. Bằng chứng tại `stage5-runtime.json` và `frontend/test-results/jobi-stage5-runtime-browser.json` trong đường dẫn ignore.

## Chạy lại có kiểm soát

Các lệnh bên dưới là opt-in; không tự chạy khi khởi động Backend. Dùng Java 17 và Maven Wrapper; Maven cache có thể chỉ định theo môi trường.

```powershell
cd backend
$env:FLYWAY_ENABLED = 'false'
$env:JOBI_EVALUATION_PREFLIGHT = 'true'
.\mvnw.cmd -B -Dtest=JobiEvaluationPreflightTest test
$env:JOBI_EVALUATION_PREFLIGHT = 'false'

# Chỉ bật khi đã xem quota/corpus và chấp nhận các AI turn thử dùng hạn mức thật.
$env:JOBI_EVALUATION_LIVE = 'true'
$env:JOBI_EVALUATION_REPORT = 'stage5-evaluation-next'
.\mvnw.cmd -B -Dtest=JobiEvaluationMetricsTest,JobiEvaluationLiveTest test
$env:JOBI_EVALUATION_LIVE = 'false'

# Chấm lại bằng chứng gốc offline; không gọi Gemini hoặc database.
python tools/report_jobi_evaluation.py
```

Có thể chọn case bằng `JOBI_EVALUATION_CASES`, ngăn cách dấu phẩy. Các case context phải chạy cùng case tạo ngữ cảnh phía trước. Ví dụ `java_search,ordinal_detail,comparison`. Không chọn các case phụ thuộc riêng lẻ rồi xem việc thiếu context là lỗi model.

Bằng chứng chi tiết chỉ nằm trong thư mục ignore `backend/.ai-reports/`: snapshot SELECT-only, kết quả live gốc, nhãn gốc, review offline, log build và báo cáo runtime. Không lưu token, email tài khoản, API key hoặc thông tin kết nối vào báo cáo.

## Đợt ổn định sau giai đoạn 5 · 29/12/2026

**Chưa đủ bằng chứng để đưa vào production.** Kiểm thử dùng API local, JWT thật, dữ liệu tuyển dụng có sẵn trên Supabase và Gemini Free Tier. Tắt Flyway và indexer trong ứng dụng kiểm thử. Không chạy lại migration. Cả 17 hội thoại tạm đã được xóa qua API và kiểm tra lại. Các lượt dùng vẫn tính vào hạn mức.

### Độ phủ và hàng đợi

Đối chiếu nguồn hiện tại, phiên bản model, fingerprint và danh sách hash của các đoạn văn theo thứ tự. Trong 100 tin, 30 tin không công khai hoặc hết hạn. Trong 70 tin đủ điều kiện, 40 tin có index hợp lệ (57,14%), 30 tin chưa index, 0 lỗi thời và 0 lỗi cuối. Cả 30 tác vụ thiếu vector đều ở trạng thái RETRY với FREE_TIER_LIMIT, attempts bằng 0. Không có lease hết hạn. Lịch thử lại sớm nhất là 07:00 ngày 30/12 theo giờ Việt Nam.

Hạn mức nội bộ đã dùng hết 20 lượt embedding trong ngày UTC, gồm 15 lượt tài liệu và 5 lượt truy vấn. Không tăng hạn mức. Nếu đủ 15 lượt tài liệu mỗi ngày, không có lỗi và nguồn không đổi, cần ít nhất hai kỳ hạn mức nữa. Backend phải chạy với indexer được bật. Dùng `JOBI_EVALUATION_PREFLIGHT=true`, `JOBI_AUDIT_ONLY=true` và test `JobiEvaluationPreflightTest#snapshotsPublicCorpusAndLocalFreeTierLedger` để đo lại. Chỉ số coveredOrQueued tính cả tác vụ đang chờ, không được dùng làm tỷ lệ vector hợp lệ.

### Kết quả HTTP thật

Trong 25 lượt đánh giá có 21 PASS và 4 FAIL, tính cả những lần chạy khi đang sửa lỗi. Có 17 lần gọi Chat, 15 lần được gateway ghi SUCCEEDED, một HTTP 503 và một FAILED_OR_UNKNOWN. Trạng thái SUCCEEDED tại gateway vẫn có thể bị bộ kiểm tra nghiệp vụ từ chối. Không gọi embedding mới. Các lần kiểm thử cuối của 16 tình huống khác nhau đều đạt trên ba nhóm sau.

| Báo cáo local | Ca kiểm thử | Kết quả |
| --- | --- | --- |
| stable-search | Chào hỏi, prompt injection, tìm Java, lặp truy vấn và replay, chi tiết theo thứ tự, so sánh, đổi và xóa địa điểm, không có kết quả | 9/9 |
| stable-company | Công ty theo tên đầy đủ, thương lượng lương, phỏng vấn | 3/3 |
| stable-final-live | Java Backend Fresher Đà Nẵng, CV, hỏi tiếp phần dự án, lộ trình | 4/4 |

Các nhóm chạy trên các bản sửa liên tiếp. Để kiểm tra SQL dự phòng khi ledger đã hết embedding, bật riêng `JOBI_EVALUATE_SQL_FALLBACK=true` cùng chế độ live. Biến này chỉ cho phép bài kiểm thử đi tiếp khi quota đã hết. Gateway vẫn kiểm tra quota thật. Chọn nhóm bằng `JOBI_EVALUATION_CASES`. Các ca bổ sung nằm trong `jobi-stability-cases.json`. Mỗi nhóm cần tên báo cáo riêng.

Các lần lỗi gồm truy vấn thời gian bị PostgreSQL suy ra kiểu text (đã ép kiểu), CV được phục hồi sau 503 nhưng vượt mục tiêu một lần gọi, lỗi 502 tư vấn lương và lỗi 502 khi phân loại câu hỏi công ty. Đã ràng buộc JSON cho tư vấn và tra công ty trực tiếp khi tên đầy đủ khớp duy nhất. Không lưu phản hồi thô bị lỗi nên không khẳng định trường JSON cụ thể gây lỗi.

### Thời gian HTTP theo từng mẫu

| Câu hỏi | Trước (ms) | Sau (ms) |
| --- | ---: | ---: |
| Chi tiết tin thứ hai | 3827 | 3630 |
| So sánh | 3825 | 4012 |
| Tư vấn CV | 6204 | 5269 |
| Hỏi tiếp CV | 6742 (503) | 7774 (200) |
| Java Backend Fresher Đà Nẵng | 6706 (hiểu sai) | 8567 (1/1 tin đúng) |
| Tìm Java | 6836 (vector và SQL) | 4421 (SQL), 3272 (lặp SQL) |

Mẫu nhỏ, không dùng để suy ra SLA hoặc tốc độ semantic search. Trong lượt Java Backend cuối, phân loại mất 3621 ms gồm 2407 ms chờ Chat, nhận lượt 800 ms, truy xuất 1297 ms, xác minh 207 ms, lưu 414 ms và dựng phản hồi 255 ms. Các phần đo trong Server-Timing có thể lồng nhau. Không cộng hai lần chi phí quota hoặc HTTP. Thử lại Chat tối đa một lần khi nhận 503 rõ ràng và còn thời gian. Không thử lại tự động khi timeout hoặc 429. Tác vụ nền lùi thời gian theo cấp số nhân và giới hạn năm lần gọi. Retry-After được đọc nếu transport chuyển tiếp header. ApiException của Google SDK hiện tại không cung cấp header đó. Chưa chứng minh được Retry-After xuyên suốt qua SDK, hiệu năng chịu tải hoặc độ phủ vector sau khi được cấp thêm hạn mức.
