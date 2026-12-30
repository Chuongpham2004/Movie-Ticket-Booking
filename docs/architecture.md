# Kiến trúc

## Tổng thể

```mermaid
flowchart LR
    U[Trình duyệt] -->|HTTPS| N[Nginx<br/>cổng vào duy nhất]
    N --> W[web<br/>React]
    N --> I[identity]
    N --> M[movie]
    N --> C[cinema]
    N --> S[schedule]
    N --> B[booking]
    N --> P[payment]
    N -. chỉ quản trị viên .-> G[Grafana]
    S -->|REST| M
    S -->|REST| C
    S <-->|sự kiện| Q[(RabbitMQ)]
    B <-->|sự kiện| Q
    P <-->|sự kiện| Q
    Q -->|sự kiện| NT[notification]
    NT -->|SMTP| MP[Mailpit]
    I & M & C & S & B & P & NT --> DB[(PostgreSQL<br/>mỗi service một database)]
```

- Client chỉ gặp Nginx. `/actuator`, `/internal` và đường dẫn API không có trong danh sách luôn trả `404`.
- Mỗi service tự kiểm tra JWT bằng khóa công khai của identity (`/internal/jwks`), nên không phải gọi identity cho mỗi request.
- Gọi đồng bộ (REST) chỉ có ở một chỗ: schedule hỏi movie và cinema khi tạo suất chiếu. Lời gọi có timeout, retry có giới hạn và circuit breaker.
- Mọi việc nối nhiều service khác đều đi bằng sự kiện qua RabbitMQ, có transactional outbox ở bên gửi và bảng chống lặp ở bên nhận.

## Service và dữ liệu

| Service | Dữ liệu sở hữu | Gửi | Nhận |
|---|---|---|---|
| identity | Tài khoản, refresh token | | |
| movie | Phim, thể loại | | |
| cinema | Rạp, phòng, ghế | | |
| schedule | Suất chiếu, giá | `showtime.created`, `showtime.cancelled` | |
| booking | Bản sao suất và ghế để bán, booking, trạng thái saga | `payment.create`, `payment.cancel`, `payment.refund`, `booking.confirmed`, `booking.cancelled` | `showtime.*`, `payment.succeeded`, `payment.failed`, `payment.refunded` |
| payment | Khoản thanh toán mô phỏng | `payment.succeeded`, `payment.failed`, `payment.refunded` | `payment.create`, `payment.cancel`, `payment.refund` |
| notification | Email chờ gửi | | `booking.confirmed`, `booking.cancelled` |
| web | Không có, chỉ là file tĩnh | | |

Mỗi service có database và tài khoản PostgreSQL riêng, không kết nối được sang database khác. booking giữ bản sao suất chiếu và ghế nhận từ sự kiện, nên vẫn bán vé được khi schedule hay cinema ngừng.

Hợp đồng nằm trong `contracts/`: OpenAPI cho REST, JSON Schema cho từng sự kiện. Test kiểm tra sự kiện thật với các schema này.

## Luồng nghiệp vụ

- Đặt vé, thanh toán, hết hạn giữ ghế, tiền đến trễ, hủy suất chiếu: [saga.md](saga.md).
- Triển khai, backup, rollback: [deployment.md](deployment.md).
- Metrics, cảnh báo, log tập trung: [observability.md](observability.md).

## Các quyết định và lý do

| Quyết định | Lý do | Cái giá |
|---|---|---|
| Monorepo, Gradle multi-project | Một PR đổi được cả hợp đồng lẫn hai phía; CI chỉ build service thay đổi nhưng vẫn E2E cả hệ thống | Mọi service build lại khi thư viện chung đổi |
| Saga điều phối (orchestration) đặt ở booking | Trạng thái nằm một chỗ, dễ xử lý thời hạn và dễ tra khi có sự cố | booking biết về payment và notification |
| Outbox và inbox thay vì gửi thẳng lên RabbitMQ | Không mất sự kiện khi RabbitMQ ngừng, không xử lý lặp khi sự kiện gửi lại | Dữ liệu giữa các service khớp sau một khoảng trễ ngắn |
| Một PostgreSQL, mỗi service một database | VPS nhỏ; vẫn tách dữ liệu và quyền truy cập | PostgreSQL ngừng thì mọi service ngừng |
| Nginx thay cho Spring Cloud Gateway | Ít RAM hơn một JVM, đủ cho định tuyến, giới hạn tốc độ, TLS và kiểm tra quyền vào Grafana | Không có định tuyến động |
| JWT RS256 kiểm tra tại từng service | identity ngừng thì người đã đăng nhập vẫn dùng được | Không thu hồi được access token trước khi hết 15 phút |
| Docker Compose trên một VPS | Đủ cho quy mô môn học, dễ hiểu, deploy và rollback bằng script | Không tự co giãn; VPS hỏng thì cả hệ thống ngừng |
| Grafana nhúng sau `auth_request` | Quản trị viên xem số liệu ngay trong trang mà không cần tài khoản Grafana hay SSH | Mỗi request tới Grafana thêm một lần hỏi identity |
