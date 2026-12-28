# Movie Ticket Booking

Hệ thống đặt vé xem phim theo kiến trúc microservices: Java 21, Spring Boot 4.2, PostgreSQL, RabbitMQ, Nginx, Docker Compose, GitHub Actions.

## Trạng thái

| Phần | Tình trạng |
|---|---|
| Build, thư viện chung, Compose, CI | Có |
| Bảy service và saga đặt vé | Có |
| Tự động deploy, HTTPS, backup, rollback | Có, xem [docs/deployment.md](docs/deployment.md) |
| Prometheus, Grafana, cảnh báo, EFK | Có, xem [docs/observability.md](docs/observability.md) |
| Hủy suất chiếu và hoàn tiền | Có, xem [docs/saga.md](docs/saga.md#hủy-suất-chiếu) |
| Giao diện web cho khách và quản trị viên, Grafana trong trang quản trị | Có, xem [Giao diện web](#giao-diện-web) |

Bản đang chạy: <https://chieubong.tech>. Cách triển khai: [docs/deployment.md](docs/deployment.md).

## Chạy trên máy

Cần JDK 21 trở lên và Docker đang chạy. Trên Windows dùng Git Bash.

```bash
bash infra/scripts/init-env.sh      # tạo .env với mật khẩu và khóa JWT ngẫu nhiên
./gradlew check bootJar
bash infra/scripts/build-images.sh
docker compose -f infra/compose/compose.yaml up -d --wait
bash infra/scripts/smoke-test.sh http://localhost:8080
```

- Giao diện web: <http://localhost:8080>
- API: <http://localhost:8080/api/v1/movies>
- Tài khoản quản trị: `ADMIN_EMAIL` và `ADMIN_PASSWORD` trong `infra/compose/.env`
- Email vé (Mailpit, không gửi ra ngoài): <http://localhost:8025>
- RabbitMQ: <http://localhost:15672>, tài khoản trong `.env`
- Dừng: `docker compose -f infra/compose/compose.yaml down` (thêm `-v` sẽ **xóa dữ liệu**)

Mật khẩu database chỉ được đọc khi tạo volume lần đầu. Đổi `.env` sau đó không đổi mật khẩu trong PostgreSQL.

## Giao diện web

React, TypeScript và Vite, trong thư mục `frontend/`. Image `web` gồm các file đã build và một Nginx nhỏ; nó được build, quét, gắn tag và rollback cùng các service.

- **Khách:** banner phim đang chiếu, tab phim đang chiếu và sắp chiếu, trang lịch chiếu theo ngày (`/lich-chieu`), chọn ghế trên sơ đồ phòng, giữ ghế 5 phút, thanh toán mô phỏng (thành công hoặc lỗi), xem vé và tiền hoàn.
- **Quản trị viên** (`/admin`): xem ba dashboard Grafana ngay trong trang, thêm phim (kèm ảnh poster và trailer YouTube), rạp, phòng, suất chiếu, và hủy suất chiếu.
- **Poster và trailer:** poster là đường dẫn HTTPS tới ảnh ở trang khác; không có hoặc tải lỗi thì hiện poster chữ. Trailer phát bằng trình phát `youtube-nocookie.com` trong hộp thoại. CSP của trang chỉ mở thêm đúng hai thứ này.
- Khi có lỗi, giao diện hiện **mã truy vết**. Tìm mã này trong Kibana để thấy đường đi của request.

Sửa giao diện với hệ thống đang chạy bằng Docker Compose (cần Node.js 24):

```bash
cd frontend
npm ci
npm run dev      # http://localhost:5173, API và Grafana đi qua http://localhost:8080
npm test
```

Grafana hiện trong trang quản trị nếu phần giám sát đang chạy (xem [docs/observability.md](docs/observability.md)).

## Service

| Service | Đường dẫn | Việc |
|---|---|---|
| identity | `/api/v1/auth`, `/api/v1/users/me` | Đăng ký, đăng nhập, JWT RS256, refresh token dùng một lần |
| movie | `/api/v1/movies`, `/api/v1/genres` | Phim và thể loại |
| cinema | `/api/v1/cinemas`, `/api/v1/rooms` | Rạp, phòng, sơ đồ ghế |
| schedule | `/api/v1/showtimes` | Suất chiếu, giá vé |
| booking | `/api/v1/bookings`, `/api/v1/showtimes/{id}/seats` | Giữ ghế, xác nhận, điều phối saga |
| payment | `/api/v1/payments` | Thanh toán mô phỏng, hoàn tiền |
| notification | Không có API | Gửi email vé |

Kiến trúc và lý do chọn: [docs/architecture.md](docs/architecture.md). Cách các service phối hợp khi đặt vé: [docs/saga.md](docs/saga.md). Kiểm thử rủi ro: [docs/risks.md](docs/risks.md). Kịch bản demo: [docs/demo.md](docs/demo.md).

Client luôn đi qua Nginx. Mỗi service tự kiểm tra JWT bằng khóa công khai của identity.

## Cấu trúc

| Thư mục | Nội dung |
|---|---|
| `build-logic/` | Quy ước Gradle dùng chung |
| `libs/web/` | Correlation ID, định dạng lỗi, kiểm tra JWT |
| `libs/messaging/` | Transactional outbox, inbox chống lặp, dead-letter queue |
| `services/` | Mỗi service một module và một database riêng |
| `frontend/` | Giao diện web |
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
| `python infra/scripts/risk-test.py` | Kiểm sáu rủi ro kỹ thuật của đề cương; chỉ dùng trên máy |
| `python infra/scripts/demo-showtimes.py URL --days 3` | Tạo suất chiếu cho những ngày tới |
| `python infra/scripts/resilience-test.py` | Làm hỏng từng service giữa lúc đặt vé; chỉ dùng trên máy |
| `bash infra/scripts/scan-images.sh` | Quét lỗ hổng image bằng Trivy |

## Quy trình đóng góp

1. Tạo nhánh từ `main`: `feature/...`, `fix/...`.
2. Commit theo Conventional Commits: `feat(movie): add genre filter`.
3. Mở Pull Request. Chỉ merge khi `ci-gate` đạt và đã được review.
