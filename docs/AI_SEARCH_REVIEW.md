# Jobi — Rà soát tìm kiếm và phản hồi ngày 29/12/2026

Đã đối chiếu tám truy vấn với dữ liệu Supabase thật bằng JDBC transaction chỉ đọc, không khởi động Spring trong bài kiểm tra dữ liệu. Không gọi Gemini thật, không tạo embedding và không sửa schema, migration hoặc lịch sử hội thoại. Báo cáo trước/sau và log nằm trong thư mục ignore backend/.ai-reports.

Nguyên nhân được tái hiện ở truy vấn “Tìm việc Java tại Hà Nội”. Bộ nhận diện local tra catalog rồi thay từ khóa Java bằng toàn bộ tên kỹ năng “Lập trình Java”. Cụm đó không khớp liền nhau trong chức danh “Lập trình viên Java Backend”. Hai tin đều có kỹ năng Java, Spring Boot, SQL. Khi mất lợi thế khớp chức danh, ngày đăng và các tín hiệu phụ đưa “Kỹ sư kiểm thử phần mềm – Fresher” lên trước. Câu này không gọi Gemini để phân loại.

Bộ nhận diện nay giữ từ khóa người dùng, có dấu và cách viết gốc. Nhận diện được một kỹ năng trong catalog dùng làm bằng chứng tìm kiếm; điều này không tự chuyển thành bộ lọc kỹ năng bắt buộc. Các skillIds do Candidate chủ động chọn hoặc được Query Planner ghi nhận vẫn giữ semantics OR hiện có. Không có ID, ngành hay địa điểm được hardcode trong giải pháp sản phẩm.

Ranking kiểm tra lại các bộ lọc và nguồn OPEN/còn hạn, rồi ưu tiên độ xác minh lương, chức danh, kỹ năng, số từ khóa khớp và điểm ở yêu cầu/mô tả. Điểm fusion chỉ quyết định sau các tín hiệu trên. SQL lấy tập ứng viên cũng ưu tiên chức danh/kỹ năng trước khi giới hạn 30 bản ghi. Không dùng một tin chỉ cùng địa điểm để lấp số lượng. Tin chỉ nhắc từ khóa trong mô tả mà không có bằng chứng ở chức danh, kỹ năng hay yêu cầu cũng không được dùng để lấp card. Tin kiểm thử có Java thật vẫn được giữ và xếp sau chức danh Java.

Tiêu chí được hydrate bằng tên thật từ catalog, tối đa một truy vấn bổ sung cho cả trang tin nhắn. Bài SELECT-only xác nhận chip nhiều kỹ năng có giá trị “Lập trình Java, Spring Boot, React”. Không suy ra tên từ ID hoặc văn bản LLM. Tên không còn trong catalog không được tự bịa. Tiêu chí kinh nghiệm được tách khỏi từ khóa, số tiền có phân nhóm theo tiếng Việt. Gợi ý tham khảo trùng với kỹ năng đã áp dụng được bỏ khỏi phần hiển thị. Xóa kỹ năng vẫn là xóa toàn bộ tiêu chí kỹ năng vì bảy API hiện có chỉ hỗ trợ thao tác đó.

Câu dẫn được tạo từ số card đã tái xác minh và tiêu chí hiện tại. Ví dụ sau sửa là “Mình tìm được 2 vị trí liên quan đến Java tại Hà Nội. Bạn tham khảo các công việc dưới đây nhé!”. Không gọi thêm Gemini để viết lời dẫn. Lịch sử cũ vẫn giữ nội dung đã lưu.

| Truy vấn | Trước | Sau |
| --- | --- | --- |
| Java tại Hà Nội | Kiểm thử Fresher trước Java Backend Intern | Java Backend Intern trước kiểm thử Fresher; hai tin liên quan |
| Java Backend Fresher tại Đà Nẵng | Một tin Java Backend Fresher | Giữ đúng tin và địa điểm |
| React tại TP.HCM | Không có kết quả theo nhãn kỹ năng | Không có bằng chứng SQL phù hợp; INCOMPLETE vì semantic không khả dụng |
| Kiểm thử phần mềm | Rỗng do ép nhãn kỹ năng | Hai tin kiểm thử, Fresher và Intern |
| Lương trên 10 triệu | Khoảng lương giao với mốc, bao gồm bằng mốc | Top 5 có cận trên lương công bố lớn hơn 10 triệu VND |
| Kế toán không yêu cầu kinh nghiệm | Rỗng do tách cụm kinh nghiệm thành từng từ | Bốn tin gần phù hợp, kế toán Fresher/Intern đứng trước kiểm toán; nhãn NEAR và cảnh báo |
| Chỉ lấy công việc tại Hà Nội | Luồng này trước đây chưa nhận đúng mẫu local | Kiểm thử tiếp nối Java bằng context thật trong planner, trả hai tin tại Hà Nội |
| Không có việc phù hợp, dùng Java tại Trường Sa | Rỗng | NO_MATCH, không nới địa điểm |

Bốn ca Java Hà Nội, React, kiểm thử và tiếp nối địa điểm kiểm tra bộ nhận diện local thật. Bốn ca còn lại đưa đầu ra phân tích có cấu trúc dự kiến vào planner thật, rồi chạy SQL thật. Chưa chạy lại Gemini classification cho bốn câu này. Vì vậy bảng không phải chứng nhận end-to-end ngôn ngữ tự nhiên cho mọi câu hỏi.

Yêu cầu “trên” dùng lại cơ chế salaryAbove đã có để loại bằng mốc và NULL, có currency. Đây là so sánh cận trên khoảng lương được công bố, không phải lời hứa lương tối thiểu. Lọc khoảng lương thông thường vẫn giữ semantics giao khoảng theo thiết kế. Kinh nghiệm vẫn là dữ liệu văn bản, không có cột số năm cấu trúc. Các tin dùng từ Fresher/Intern thay cho cam kết “không yêu cầu kinh nghiệm” được xem gần phù hợp và cần đọc yêu cầu gốc.

Giao diện fallback dùng màu vàng nhạt, giữ thông báo “Kết quả có thể chưa đầy đủ.” và “Jobi đang tìm kiếm theo từ khóa và bộ lọc.”. Nút “Xem lý do” mở phần giải thích cố định, an toàn. Không render exception/stack trace. Giảm khoảng cách tin và card, giữ vùng cuộn riêng với composer. Tải tin cũ bảo toàn vị trí đang đọc theo offset của phần tử neo.

Kết quả kiểm tra cuối:

- Maven clean package thành công, 370 test được nhận diện, 358 thành công, 12 test opt-in bỏ qua, không lỗi.
- Frontend 46/46 test thành công. Sau lần chỉnh cuối cảnh báo, chạy lại bốn test có liên quan, cả bốn thành công. npm run build thành công.
- Kiểm thử trình duyệt bao gồm desktop/mobile, cảnh báo đóng/mở, cuộn đọc lịch sử, phân trang và màn hình hẹp. Dữ liệu phản hồi mô phỏng chỉ dùng trong test cô lập.
- Hàng đợi vẫn 30 RETRY. Ledger trước/sau vẫn 15 DOCUMENT_EMBED, 5 QUERY_EMBED, 34 CHAT trong ngày UTC. Không tăng/reset quota. Mã nguồn đồng bộ embedding không thay đổi.
- Không kiểm thử Hybrid thật vì hết hạn mức embedding. Unit test có semantic được mô phỏng chỉ chứng minh kiểm tra nguồn, xếp hạng và fallback trong điều kiện cô lập.

Các file sản phẩm Backend đã sửa nằm trong package com.jobconnect.ai, gồm JobiFastIntentRouter, JobiSearchRanker, JobiKnowledgeRepository, JobiRagService, JobiQueryPlanner, JobiSearchTerms, JobiPresentation, JobiAnswerAssembler, JobiFallbackService và JobiChatService.

Frontend sửa JobiMessage.jsx, JobiAssistant.jsx và jobi.css. API client và hợp đồng request/response giữ nguyên.

Các test Backend cập nhật gồm JobiFastIntentRouterTest, JobiSearchRankerTest, JobiSearchTermsTest, JobiPresentationTest, JobiQueryPlannerTest, JobiFallbackServiceTest, JobiRetrievalFallbackTest và JobiIntentApiIntegrationTest. Thêm JobiSearchReadOnlyTest với cờ opt-in JOBI_SEARCH_READONLY=true. Frontend cập nhật jobi-browser.test.mjs.

Hạn chế còn lại là chất lượng phụ thuộc độ đầy đủ của nhãn kỹ năng và văn bản tuyển dụng, phép tìm kiếm hiện tại chưa giải quyết mọi biến thể từ đồng nghĩa/phủ định và chưa có benchmark diện rộng. Không kết luận Hybrid Search đã được cải thiện qua kiểm thử thực tế trong đợt này.
