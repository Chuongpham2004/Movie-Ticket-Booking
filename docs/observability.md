# Giám sát và log

```mermaid
flowchart LR
    S[7 service, RabbitMQ, Nginx, máy chủ] -- metrics --> P[Prometheus]
    P --> G[Grafana]
    P -- cảnh báo --> A[Alertmanager] -- email --> M[Mailpit]
    S -- log JSON --> F[Fluent Bit] --> E[Elasticsearch] --> K[Kibana]
```

Phần này là một project Compose riêng (`infra/monitoring`). Nếu nó hỏng khi deploy, workflow báo đỏ nhưng bản ứng dụng mới vẫn chạy, không bị rollback.

## Grafana trong trang quản trị

Đăng nhập bằng tài khoản quản trị rồi mở **Quản trị → Hệ thống**. Trang này đổi access token lấy một cookie `HttpOnly` chỉ gửi tới `/grafana/`. Trước mỗi request tới `/grafana/`, Nginx hỏi identity-service (`auth_request`) xem cookie có phải của quản trị viên không. Khách và người chưa đăng nhập nhận `401`.

Grafana không cần tài khoản riêng: ai qua được Nginx đều chỉ được xem, không sửa được dashboard. Cookie hết hạn cùng access token, và trang quản trị tự xin lại sau mỗi ba phút.

## Mở giao diện qua SSH

Mọi giao diện chỉ mở trên `127.0.0.1` của VPS. Trong Bitvise, tạo mục C2S với cổng nghe và cổng đích giống nhau, máy đích `127.0.0.1`:

| Cổng | Giao diện | Đăng nhập |
|---|---|---|
| 3000 | Grafana, tại `/grafana/` | Xem không cần đăng nhập; muốn sửa thì đăng nhập `admin`, mật khẩu `GRAFANA_PASSWORD` trong `~/cinema/.env` |
| 5601 | Kibana | Không cần |
| 8025 | Mailpit: email vé và email cảnh báo | Không cần |
| 9090, 9093 | Prometheus, Alertmanager | Không cần |

Kibana cần hơn 1 GB RAM nên chỉ bật khi dùng:

```bash
cd ~/cinema
alias mon='docker compose --env-file .env -f infra/monitoring/compose.yaml --profile kibana'
mon up -d --wait kibana kibana-setup   # khoảng một phút
mon stop kibana                        # tắt khi xong
```

Tắt Kibana không làm mất log.

## Chạy trên máy

Chạy ứng dụng trước, rồi:

```bash
docker compose --env-file infra/compose/.env -f infra/monitoring/compose.yaml up -d --wait
```

## Dashboard

1. **Tổng quan:** service nào đang chạy, cảnh báo, tỷ lệ lỗi, tốc độ, RAM, ổ đĩa, hạn chứng chỉ.
2. **Từng service:** request, thời gian phản hồi, heap, kết nối database.
3. **Đặt vé và saga:** booking theo trạng thái, tranh ghế, hoàn tiền, sự kiện tồn đọng, email vé.

## Cảnh báo

| Cảnh báo | Khi nào |
|---|---|
| ServiceDown, GatewayDown | Không trả lời trong 1 phút |
| HighErrorRate | Hơn 5% request lỗi 5xx trong 2 phút |
| SlowRequests | p95 trên 1 giây trong 5 phút |
| DeadLetters | Có sự kiện không xử lý được |
| OutboxStuck | Sự kiện không gửi được trong khoảng 4 phút |
| TicketEmailFailed | Email vé hết lượt gửi lại |
| CertificateExpiring | Chứng chỉ còn dưới 2 ngày, tức là tự gia hạn đang lỗi |
| ContainerOutOfMemory, ContainerMemoryHigh | Container bị dừng vì hết RAM, hoặc dùng trên 90% |
| ServerMemoryLow, DiskAlmostFull | Còn dưới 10% RAM, dưới 15% ổ đĩa |
| MonitoringTargetDown | Không lấy được metrics trong 5 phút |

Mỗi email nêu chuyện gì xảy ra và việc cần làm. Quy tắc có test trong `alerts.test.yml`, chạy trong CI.

## Tìm một request

Mỗi response có header `X-Correlation-ID`. Mã này đi theo request qua REST, RabbitMQ và cả các bước chạy nền. Trong Kibana, mở **Discover** và tìm:

```
correlationId : "mã-cần-tìm"
```

Thêm cột `compose_service` và `message`, xếp theo thời gian, sẽ thấy cả đường đi, ví dụ: payment → nginx → booking → notification.

## Dữ liệu và giới hạn

- Metrics giữ 7 ngày, tối đa 2 GB. Log giữ 5 ngày.
- Log không chứa mật khẩu, token hay địa chỉ email của khách.
- Cảnh báo nằm trong Mailpit trên cùng VPS. Khi cả VPS ngừng thì không có email nào được gửi. Muốn khắc phục cần một dịch vụ theo dõi từ bên ngoài.
- Elasticsearch và Kibana không đặt mật khẩu. Chúng chỉ nằm trong mạng riêng, và muốn mở Kibana phải có quyền SSH vào VPS.
