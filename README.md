# Movie Ticket Booking

Hệ thống đặt vé xem phim theo kiến trúc microservices: Java 21, Spring Boot 4.2, PostgreSQL, RabbitMQ, Nginx, Docker Compose, GitHub Actions.

## Trạng thái

| Phần | Tình trạng |
|---|---|
| Build, thư viện chung, movie-service, Compose, CI | Có |
| identity, cinema, schedule | Chưa làm |
| booking, payment, notification (saga) | Chưa làm |
| CD, rollback | Chưa làm |
| Prometheus, Grafana, EFK | Chưa làm |

## Chạy trên máy

Cần JDK 21 trở lên và Docker đang chạy. Trên Windows dùng Git Bash.

```bash
cp infra/compose/.env.example infra/compose/.env   # rồi thay mọi change-me
./gradlew check bootJar
bash infra/scripts/build-images.sh
docker compose -f infra/compose/compose.yaml up -d --wait
bash infra/scripts/smoke-test.sh http://localhost:8080
```

- API: <http://localhost:8080/api/v1/movies>
- RabbitMQ: <http://localhost:15672>, tài khoản trong `.env`
- Dừng: `docker compose -f infra/compose/compose.yaml down` (thêm `-v` sẽ **xóa dữ liệu**)

Mật khẩu database chỉ được đọc khi tạo volume lần đầu. Đổi `.env` sau đó không đổi mật khẩu trong PostgreSQL.

## Cấu trúc

| Thư mục | Nội dung |
|---|---|
| `build-logic/` | Quy ước Gradle dùng chung |
| `libs/web/` | Correlation ID, định dạng lỗi, kiểm tra JWT |
| `libs/messaging/` | Transactional outbox, inbox chống lặp, dead-letter queue |
| `services/` | Mỗi service một module và một database riêng |
| `contracts/openapi/` | Hợp đồng API, viết trước khi code |
| `infra/` | Dockerfile, Compose, Nginx, script |

Chọn **monorepo** vì dự án nhỏ, hợp đồng và hạ tầng thay đổi cùng code, và một commit xác định đúng một bản phát hành.

## Lệnh thường dùng

| Lệnh | Việc |
|---|---|
| `./gradlew test` | Unit test, không cần Docker |
| `./gradlew integrationTest` | Test với PostgreSQL và RabbitMQ thật (Testcontainers) |
| `./gradlew spotlessApply` | Tự sửa định dạng code |
| `bash infra/scripts/scan-images.sh` | Quét lỗ hổng image bằng Trivy |

## Quy trình đóng góp

1. Tạo nhánh từ `main`: `feature/...`, `fix/...`.
2. Commit theo Conventional Commits: `feat(movie): add genre filter`.
3. Mở Pull Request. Chỉ merge khi `ci-gate` đạt và đã được review.
