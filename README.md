# FrenchGuide backend

Spring Boot 4.1.2, Java 21+, PostgreSQL và MongoDB.

## Cấu trúc mã nguồn

Package gốc hiện tại là `FrenchGuide`.

```text
src/main/java/FrenchGuide/
├── Application.java
├── config/
│   ├── DatabaseConfig.java
│   ├── MongoCollectionInitializer.java
│   └── SecurityConfig.java
├── controller/
│   ├── VocabularyController.java
│   └── VocabularyExceptionHandler.java
├── service/
│   └── VocabularyService.java
├── exception/
│   ├── InvalidVocabularyException.java
│   └── VocabularyNotFoundException.java
├── entity/
│   ├── postgres/
│   │   ├── User.java
│   │   └── SrsProgress.java
│   └── mongo/
│       ├── Conjugation.java
│       ├── Grammar.java
│       ├── ReviewLog.java
│       ├── Topic.java
│       ├── UserVocabulary.java
│       └── Vocabulary.java
└── repository/
    ├── postgres/
    │   ├── UserRepository.java
    │   └── SrsProgressRepository.java
    └── mongo/
        ├── ConjugationRepository.java
        ├── GrammarRepository.java
        ├── ReviewLogRepository.java
        ├── TopicRepository.java
        ├── UserVocabularyRepository.java
        └── VocabularyRepository.java
```

`DatabaseConfig` quét JPA entity tại `FrenchGuide.entity.postgres`, JPA repository tại
`FrenchGuide.repository.postgres` và MongoDB repository tại `FrenchGuide.repository.mongo`.
`Vocabulary` khai báo đầy đủ document từ vựng, gồm nghĩa, ví dụ, phát âm, chia động từ
và mẫu ngữ pháp. Các model còn lại hiện chỉ khai báo ID.

API CRUD có tại `/api/vocabularies`, yêu cầu Bearer JWT.
Xem [hướng dẫn API và payload mẫu](docs/vocabularies-api.md).
Sinh JSON từ Google Gemini bằng `ok.java`: [hướng dẫn cấu hình và chạy](docs/google-vocabulary-generator.md).

`MongoCollectionInitializer` tạo sáu collection khi ứng dụng khởi động:

| Collection | Model | Nội dung dự kiến |
| --- | --- | --- |
| `vocabularies` | `Vocabulary` | Từ, nghĩa, ví dụ, ngữ pháp |
| `conjugations` | `Conjugation` | Bảng chia động từ |
| `grammar_rules` | `Grammar` | Quy tắc ngữ pháp |
| `topics` | `Topic` | Danh mục chủ đề |
| `user_vocabulary` | `UserVocabulary` | Tiến độ học từng từ |
| `review_logs` | `ReviewLog` | Lịch sử ôn tập SRS |

Bước khởi tạo có thể chạy lại và không thay đổi document đã có. Các collection cũ
`vocabulary`/`grammar`, nếu tồn tại, được giữ nguyên; dữ liệu chưa được chuyển tự động.

## Cấu hình và chạy

`application.properties` chứa cấu hình chung và chọn `local` làm profile mặc định.
Thông tin kết nối và khóa JWT cho môi trường local nằm trong
`src/main/resources/application-local.yml`, đã bị Git bỏ qua.

```powershell
.\mvnw.cmd spring-boot:run
.\mvnw.cmd test
```

Test tích hợp yêu cầu cả PostgreSQL và MongoDB truy cập được. Test kiểm tra `SELECT 1`,
MongoDB `ping`, phân nhóm repository và sự tồn tại của sáu collection. Test có thể tạo
collection còn thiếu; không tự tạo/cập nhật bảng PostgreSQL hoặc ghi document mẫu.
Test bảo mật dùng khóa riêng dành cho test và không cần kết nối database.
Test CRUD dùng database MongoDB tạm có tên ngẫu nhiên, tạo dữ liệu để kiểm tra
toàn bộ luồng API và xóa database tạm sau khi chạy; không sửa dữ liệu trong database chính.

## CORS và JWT

`SecurityConfig` dùng Bearer JWT HS256, không lưu session và cung cấp `JwtEncoder`,
`JwtDecoder`, `PasswordEncoder` để dùng khi triển khai đăng nhập.

| Biến môi trường | Ý nghĩa |
| --- | --- |
| `JWT_SECRET` | Khóa ký Base64, ít nhất 32 byte sau giải mã; local đã có khóa ngẫu nhiên dự phòng trong YAML riêng. |
| `JWT_ISSUER` | Giá trị claim `iss`; mặc định `frenchguide`. |
| `JWT_AUDIENCE` | Giá trị cần có trong claim `aud`; mặc định `frenchguide-api`. |
| `CORS_ALLOWED_ORIGINS` | Danh sách origin cách nhau bằng dấu phẩy; mặc định `http://localhost:3000,http://localhost:5173`. |

Token phải có chữ ký HS256 hợp lệ, `iss`, `aud`, `sub` không rỗng và `exp`.
Thời hạn token và `nbf` được kiểm tra bởi Spring Security.

Chỉ `POST /api/auth/login` và `POST /api/auth/register` được phép truy cập công khai.
Các đường dẫn còn lại yêu cầu Bearer token. Hiện chưa có controller/service đăng nhập,
đăng ký hay phát token; các đường dẫn công khai là cấu hình để triển khai các bước đó.
CORS cho phép gửi header `Authorization`, không dùng cookie xác thực.

Tham khảo API [Spring Security JWT](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html)
và [CORS](https://docs.spring.io/spring-security/reference/servlet/integrations/cors.html).
