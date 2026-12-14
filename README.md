# Movie Ticket Booking

Hệ thống đặt vé xem phim theo kiến trúc microservices: Java 21, Spring Boot 4.2, PostgreSQL, RabbitMQ, Nginx, Docker Compose, GitHub Actions.

## Trạng thái

| Phần | Tình trạng |
|---|---|
| Build, thư viện chung, Compose, CI | Có |
| identity, movie, cinema, schedule | Có |
| booking, payment, notification (saga) | Chưa làm |
| CD, rollback | Chưa làm |
| Prometheus, Grafana, EFK | Chưa làm |

## Chạy trên máy

Cần JDK 21 trở lên và Docker đang chạy. Trên Windows dùng Git Bash.

```bash
bash infra/scripts/init-env.sh      # tạo .env với mật khẩu và khóa JWT ngẫu nhiên
./gradlew check bootJar
bash infra/scripts/build-images.sh
docker compose -f infra/compose/compose.yaml up -d --wait
bash infra/scripts/smoke-test.sh http://localhost:8080
```

- API: <http://localhost:8080/api/v1/movies>
- Tài khoản quản trị: `ADMIN_EMAIL` và `ADMIN_PASSWORD` trong `infra/compose/.env`
- RabbitMQ: <http://localhost:15672>, tài khoản trong `.env`
- Dừng: `docker compose -f infra/compose/compose.yaml down` (thêm `-v` sẽ **xóa dữ liệu**)

Mật khẩu database chỉ được đọc khi tạo volume lần đầu. Đổi `.env` sau đó không đổi mật khẩu trong PostgreSQL.

## Service

| Service | Đường dẫn | Việc |
|---|---|---|
| identity | `/api/v1/auth`, `/api/v1/users/me` | Đăng ký, đăng nhập, JWT RS256, refresh token dùng một lần |
| movie | `/api/v1/movies`, `/api/v1/genres` | Phim và thể loại |
| cinema | `/api/v1/cinemas`, `/api/v1/rooms` | Rạp, phòng, sơ đồ ghế |
| schedule | `/api/v1/showtimes` | Suất chiếu, giá vé; phát sự kiện `showtime.created` |

Client luôn đi qua Nginx. Mỗi service tự kiểm tra JWT bằng khóa công khai của identity.

## Cấu trúc

| Thư mục | Nội dung |
|---|---|
| `build-logic/` | Quy ước Gradle dùng chung |
| `libs/web/` | Correlation ID, định dạng lỗi, kiểm tra JWT |
| `libs/messaging/` | Transactional outbox, inbox chống lặp, dead-letter queue |
| `services/` | Mỗi service một module và một database riêng |
| `contracts/` | Hợp đồng API (OpenAPI) và sự kiện (JSON Schema) |
| `postman/` | Collection kiểm thử E2E |
| `infra/` | Dockerfile, Compose, Nginx, script |

Chọn **monorepo** vì dự án nhỏ, hợp đồng và hạ tầng thay đổi cùng code, và một commit xác định đúng một bản phát hành.

## Lệnh thường dùng

| Lệnh | Việc |
|---|---|
| `./gradlew test` | Unit test, không cần Docker |
| `./gradlew integrationTest` | Test với PostgreSQL và RabbitMQ thật (Testcontainers) |
| `./gradlew spotlessApply` | Tự sửa định dạng code |
| `bash infra/scripts/e2e-test.sh http://localhost:8080` | Chạy Postman collection; có tạo dữ liệu, không dùng cho production |
| `bash infra/scripts/scan-images.sh` | Quét lỗ hổng image bằng Trivy |

## Quy trình đóng góp

1. Tạo nhánh từ `main`: `feature/...`, `fix/...`.
2. Commit theo Conventional Commits: `feat(movie): add genre filter`.
3. Mở Pull Request. Chỉ merge khi `ci-gate` đạt và đã được review.
