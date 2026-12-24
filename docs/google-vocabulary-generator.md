# Sinh JSON từ vựng bằng Gemini

`src/main/java/FrenchGuide/ok.java` là công cụ import local: Google Gemini → validate
`Vocabulary` → lưu trực tiếp MongoDB qua `VocabularyService`. Không cần JWT, không
cần chạy backend HTTP và không mở kết nối PostgreSQL. Các API HTTP vẫn yêu cầu JWT.
Chạy không có tham số mặc định sinh hàng loạt với mục tiêu tối đa 10.000 từ.

## Cấu hình

Đặt biến môi trường `GEMINI_API_KEY` (hoặc `GOOGLE_API_KEY`), hoặc khai báo trong
file `.env.local` tại thư mục gốc dự án. File này đã được `.gitignore` bỏ qua.

```dotenv
GEMINI_API_KEY=your-google-api-key
GEMINI_MODEL=gemini-3.8-flash
VOCABULARY_TARGET_COUNT=10000
VOCABULARY_BATCH_SIZE=5
VOCABULARY_BATCH_DELAY_MS=1000
```

`GEMINI_MODEL` là tùy chọn, mặc định `gemini-3.8-flash`; cũng chấp nhận tiền tố
`models/`. Biến môi trường cùng tên được ưu tiên so với `.env.local`.
Không đặt giá trị API key trực tiếp vào `System.getenv(...)`; hàm này nhận **tên biến**.
MongoDB được đọc từ `src/main/resources/application-local.yml`, cùng cấu hình đã
kiểm tra cho ứng dụng. Có thể đặt `MONGODB_URI` và `MONGODB_DATABASE` trong môi trường
hoặc `.env.local` để ghi đè. `VOCABULARY_MONGO_CONFIG` đổi đường dẫn YAML nếu cần.
`VOCABULARY_API_TOKEN` và `VOCABULARY_API_URL` không được dùng khi chạy `main` của `ok`.

## Chạy

Trong IntelliJ, chạy main class `FrenchGuide.ok`, để trống Program arguments và
đặt Working directory là thư mục gốc dự án. Chương trình đọc cấu hình, kiểm tra
MongoDB rồi bắt đầu các lô tối đa 5 từ, validate từng document và lưu ngay khi hợp lệ.

Các Program arguments tùy chọn:

| Arguments | Chức năng |
| --- | --- |
| để trống | Batch với mục tiêu `VOCABULARY_TARGET_COUNT`, mặc định 10.000. |
| `--batch 10` | Batch nhỏ với mục tiêu 10 từ. |
| `--check` | Kiểm tra cấu hình/kết nối MongoDB; không gọi Google, không ghi document. |
| `maison féminin` | Sinh và lưu một từ cụ thể. |

Ví dụ chế độ một từ:

```text
maison féminin
```

Hoặc từ thư mục gốc bằng PowerShell:

```powershell
.\mvnw.cmd -q compile exec:java "-Dexec.mainClass=FrenchGuide.ok" "-Dexec.args=maison féminin"
```

Từ có khoảng trắng cần được đặt trong dấu nháy kép ở Program arguments.
Tham số `genre` là tùy chọn, chỉ nhận `masculin` hoặc `féminin`. Danh từ phải có giống;
nếu không truyền, model tự xác định giống của danh từ. Các loại từ khác (động từ, tính từ,
trạng từ...) có `genre` là `null`.

## Tiến độ batch

Mục tiêu được giới hạn từ 1 đến 10.000; mỗi lô từ 1 đến 5 từ. Không yêu cầu model
trả 10.000 document trong một response. Chủ đề và chữ cái gợi ý được luân phiên.
Các từ được loại trùng sau chuẩn hóa Unicode và chữ thường, kể cả giữa các lô.

Tiến độ nằm tại `data/vocabulary-batch/` (đã bị Git bỏ qua):

- `checkpoint.json`: vị trí lô tiếp theo và JSON hợp lệ đang chờ lưu.
- `completed.jsonl`: biên nhận của các từ đã được MongoDB xác nhận lưu.
- `run.lock`: ngăn hai tiến trình dùng cùng thư mục tiến độ.

Chạy lại dùng tiến độ cũ; không phải gọi Google lại cho document đang chờ lưu.
Nếu document đã được lưu trước khi chương trình bị ngắt, ID và thông tin nhận dạng
được kiểm tra để phục hồi, không ghi đè. Chỉ chuyển đích lưu tự động khi checkpoint
còn rỗng; checkpoint đã có dữ liệu phải giữ đúng đích hoặc dùng thư mục tiến độ riêng
qua `VOCABULARY_STATE_DIR`.

Hết quota, lỗi kết nối hoặc lưu dữ liệu sẽ dừng và giữ tiến độ. Chương trình cũng
dừng sau 10 lô liên tiếp không có từ hợp lệ mới; có giới hạn tổng số yêu cầu Google
để tránh vòng lặp kéo dài. Các lỗi dữ liệu không được tính là từ đã hoàn thành.

## Cách hoạt động

- Gọi REST `generateContent` bằng Java `HttpClient`; không cần thêm Google SDK.
- Gửi schema trong `generationConfig.responseFormat.text.schema`, gồm tất cả trường
  từ vựng, các phần lồng nhau enum `part_of_speech`, `genre` và đủ 14 thì chia động từ (indicatif 8, subjonctif 4, conditionnel 2) x 6 ngôi. Schema tại
  `src/main/resources/schemas/vocabulary.schema.json`.
- Dùng thinking `LOW` cho tác vụ từ điển, giới hạn 16.384 output token; connect timeout 15 giây,
  request timeout Google 180 giây; thời gian chờ chọn server MongoDB 15 giây.
- Chỉ nhận phản hồi hoàn tất `STOP`, bỏ qua các phần thought, ghép các phần text.
- Parse JSON, kiểm tra các trường gốc bắt buộc, từ/genre được yêu cầu, timestamp null,
  rồi kiểm tra bằng Bean Validation của `Vocabulary` và `VocabularyService.validate` (genre của danh từ, `verb_details` của động từ, đủ thì và ngôi). Không in phản hồi lỗi thô hoặc key.
- Sau validation, map JSON sang `Vocabulary`, gọi cùng `VocabularyService.create`
  được API sử dụng, để giữ timestamp và quy tắc tạo mới nhất quán.
- Không tự ghi đè ID đã tồn tại. Batch chỉ phục hồi ID cũ khi word, part_of_speech
  và genre khớp (kể cả cùng `null`); từ trùng word + part_of_speech với `_id` khác bị từ chối bởi unique index; các trường hợp trùng khác dừng với lỗi rõ ràng.

Test không tốn quota Google:

```powershell
.\mvnw.cmd test
```

Test dùng Google giả lập để kiểm tra schema, kết quả lồng nhau, phản hồi bị cắt,
validation và điều phối batch có phục hồi. `VocabularyCrudTests` xác nhận lưu local
không JWT vào database MongoDB tạm và API HTTP vẫn từ chối truy cập không có JWT.

Tham khảo [Google structured outputs](https://ai.google.dev/gemini-api/docs/generate-content/structured-output)
và [generateContent API](https://ai.google.dev/api/generate-content).
