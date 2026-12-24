# Vocabulary CRUD API

Base path: `/api/vocabularies`. Mọi endpoint yêu cầu header
`Authorization: Bearer <token>` với JWT hợp lệ của ứng dụng.

| Method | Endpoint | Kết quả |
| --- | --- | --- |
| `POST` | `/api/vocabularies` | Tạo document; trả `201` và header `Location`. |
| `GET` | `/api/vocabularies?page=0&size=20` | Danh sách phân trang, sắp xếp theo `normalized_word` rồi `_id`. Bộ lọc tùy chọn: `q` (tiền tố của `normalized_word`), `topic`, `cefr_level`, `part_of_speech`, `active` (mặc định `true`; `active=false` để xem từ đã ẩn). |
| `GET` | `/api/vocabularies/{id}` | Đọc một document; trả `200`. |
| `PUT` | `/api/vocabularies/{id}` | Thay thế toàn bộ nội dung document; trả `200`. |
| `DELETE` | `/api/vocabularies/{id}` | Xóa mềm: đặt `is_active=false`, trả `204`. Thêm `?hard=true` để xóa hẳn khỏi collection. |

`page` bắt đầu từ 0; `size` từ 1 đến 100, mặc định 20.

## Request và response

Dùng [JSON mẫu `aller`](../src/test/resources/fixtures/vocabulary-aller.json) làm body
cho `POST` và `PUT`, với `Content-Type: application/json`.

JSON API và MongoDB dùng tên trường trong document chuẩn: `_id`, `normalized_word`,
`part_of_speech`, `cefr_level`, `verb_details`, `grammar_patterns`, `is_active`,
`created_at`, `updated_at`, `schema_version`, cùng các trường lồng nhau tương ứng.

- `_id` là chuỗi. Khi tạo có thể cung cấp ID như `fr_aller_verb_01` hoặc bỏ qua để
  server sinh UUID. ID gồm 1–128 ký tự, bắt đầu bằng chữ hoặc số, sau đó có thể dùng
  chữ, số, dấu chấm, gạch dưới và gạch ngang.
- `language`, `word`, `normalized_word`, `part_of_speech`, `cefr_level` và danh sách
  `meanings` không được rỗng. Mỗi nghĩa cần `sense_id` và `meaning_vi`.
- `genre` chỉ bắt buộc khi `part_of_speech` là `NOUN`; các loại từ khác có thể bỏ hoặc để `null`. Nếu có giá trị thì chỉ nhận `"masculin"` hoặc `"féminin"`, ngược lại trả `400`.
- `language` chỉ nhận `fr`. `part_of_speech` nhận `NOUN`, `VERB`, `ADJECTIVE`, `ADVERB`, `PRONOUN`, `PREPOSITION`, `CONJUNCTION`, `DETERMINER`, `INTERJECTION`, `PHRASE`.
- `verb_details` bắt buộc khi `part_of_speech` là `VERB` và không được có ở loại từ khác.
- `verb_details.conjugations` bắt buộc đủ 14 thì, mỗi thì đủ 6 ngôi `je, tu, il, nous, vous, ils` (dạng ghép lưu nguyên chuỗi, ví dụ `"j'ai été"`): `indicatif` (`present`, `passe_compose`, `imparfait`, `plus_que_parfait`, `passe_simple`, `passe_anterieur`, `futur_simple`, `futur_anterieur`), `subjonctif` (`present`, `passe`, `imparfait`, `plus_que_parfait`), `conditionnel` (`present`, `passe`). `imperatif` (`present`, `passe`) là tùy chọn, chỉ có `tu`, `nous`, `vous`. Thiếu thì, thừa thì hoặc sai ngôi trả `400`.
- Cặp (`normalized_word`, `part_of_speech`, `language`) là duy nhất (unique index); trùng trả `409`.
- CEFR nhận `A1`, `A2`, `B1`, `B2`, `C1`, `C2`. `frequency_rank` có thể `null`,
  nếu có phải lớn hơn 0. `verb_details.group`, nếu có `verb_details`, phải từ 1 đến 3.
- Các phần tử phát âm cần `locale`; ví dụ cần `fr`; mẫu ngữ pháp cần `pattern`,
  `meaning_vi`, `example`. Không chấp nhận phần tử `null` trong các danh sách.
- `conjugations` là cấu trúc mood → tense → pronoun → dạng chia, ví dụ
  `indicatif.present.je = "vais"`. Các khóa dùng chữ thường hoặc gạch dưới.
- Các danh sách tùy chọn mặc định là `[]`; `is_active` mặc định `true`,
  `schema_version` mặc định `1`. Các giá trị boolean `false` được giữ nguyên.
- `created_at` và `updated_at` do server quản lý, trả về UTC theo ISO 8601.
  Giá trị gửi từ client cho hai trường này được bỏ qua. Khi sửa giữ nguyên
  `created_at` và cập nhật `updated_at`.
- Với `PUT`, `_id` có thể bỏ qua; nếu có thì phải trùng ID trên đường dẫn.
  Gửi đầy đủ document cần lưu; các trường tùy chọn bị bỏ qua sẽ về giá trị mặc định/null.
  PUT không tạo mới khi ID chưa tồn tại.

Response danh sách:

```json
{
  "content": [],
  "page": 0,
  "size": 20,
  "total_elements": 0,
  "total_pages": 0
}
```

Response tạo/đọc/sửa là document với cấu trúc giống JSON mẫu, kèm timestamp do server cấp.

## Lỗi

| HTTP status | Tình huống |
| --- | --- |
| `400` | JSON sai, vi phạm validation, phân trang không hợp lệ, hoặc `_id` không khớp khi sửa. |
| `401` | Thiếu JWT hoặc JWT không hợp lệ. |
| `404` | ID không tồn tại khi đọc, sửa hoặc xóa. |
| `409` | Tạo document trùng `_id`; document cũ không bị ghi đè. |

Lỗi dữ liệu trả về Problem Details và trường `errors` chứa thông tin validation:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Invalid vocabulary document",
  "errors": {"word": "must not be blank"}
}
```

## Kiểm tra

```powershell
.\mvnw.cmd test
```

`VocabularyCrudTests` thực hiện CRUD với MongoDB thật trong database tạm
`fgv_t_<uuid>`, kiểm tra JSON/BSON, các lỗi và xác thực JWT.
Database tạm được xóa sau test; test không tạo document trong `french_learning_db`.
