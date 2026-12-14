# Saga đặt vé

Một lần đặt vé thay đổi dữ liệu ở ba service: booking, payment, notification. Mỗi service có database riêng nên không dùng chung transaction được. Saga chia việc thành các transaction cục bộ nối với nhau bằng sự kiện, và có bước bù trừ khi một bước không thể hoàn thành.

`booking-service` điều phối (orchestration). Trạng thái của cả quy trình nằm ở một chỗ, nên dễ xử lý thời hạn, kiểm thử và tra cứu khi có sự cố.

## Luồng thành công

```mermaid
sequenceDiagram
    actor K as Khách
    participant B as booking
    participant P as payment
    participant N as notification
    K->>B: POST /bookings
    Note over B: Một transaction: khóa ghế, giữ ghế,<br/>lưu booking và sự kiện
    B-->>K: 201 PENDING_PAYMENT
    B->>P: payment.create
    K->>P: POST /payments/{bookingId}/confirm
    P->>B: payment.succeeded
    Note over B: Ghế BOOKED, sinh mã vé
    B->>N: booking.confirmed
    N-->>K: Email vé
```

## Trạng thái

```mermaid
stateDiagram-v2
    [*] --> AWAITING_PAYMENT: giữ ghế
    AWAITING_PAYMENT --> COMPLETED: payment.succeeded
    AWAITING_PAYMENT --> RELEASED: payment.failed
    AWAITING_PAYMENT --> RELEASED: quá 5 phút
    RELEASED --> REFUNDING: payment.succeeded đến trễ
    REFUNDING --> COMPENSATED: payment.refunded
    COMPLETED --> [*]
    COMPENSATED --> [*]
```

## Rủi ro và cách xử lý

| Rủi ro | Cách xử lý | Kiểm chứng |
|---|---|---|
| Hai người chọn một ghế | Khóa dòng ghế bằng `FOR UPDATE`, theo thứ tự `seat_id` để tránh deadlock | `onlyOneOfFiftyCustomersGetsTheSeat` |
| Lưu dữ liệu xong nhưng mất sự kiện | Transactional outbox: sự kiện nằm cùng transaction, chỉ đánh dấu đã gửi khi RabbitMQ xác nhận | `sellsSeatsWhileRabbitMqIsDownAndCatchesUpLater` |
| Sự kiện bị gửi lặp | Bảng `processed_message`, và mỗi bước kiểm tra trạng thái trước khi đổi | `aRepeatedPaymentEventConfirmsOnce` |
| Tiền đến sau khi ghế đã nhả | Không lấy lại ghế; gửi lệnh hoàn tiền | `aPaymentAfterExpiryIsRefundedAndDoesNotTakeTheSeatBack` |
| Khách bấm hai lần | `Idempotency-Key` khi đặt vé; mỗi booking chỉ có một payment | `aDoubleClickCreatesOneBooking`, `payingTwiceChargesOnce` |
| Sự kiện không xử lý được | Thử lại, rồi chuyển vào hàng đợi `.dlq` | `movesAMessageThatKeepsFailingToTheDeadLetterQueue` |
| Máy chủ email ngừng | Vé vẫn được xác nhận; email gửi lại trong khoảng hai giờ | `retriesWhenTheMailServerIsDown` |

## Giới hạn đã biết

- Email có thể bị gửi hai lần nếu service chết đúng lúc vừa gửi xong, vì SMTP không có transaction.
- Dữ liệu giữa các service khớp nhau sau một khoảng trễ, thường dưới một giây. Sau khi booking hoặc RabbitMQ ngừng lâu, khoảng trễ có thể tới khoảng một phút.
- Một người có thể giữ nhiều ghế bằng nhiều booking. Hiện chỉ giới hạn 8 ghế mỗi booking.

## Diễn tập sự cố

```bash
bash infra/scripts/e2e-test.sh http://localhost:8080
python infra/scripts/resilience-test.py
```

Script lần lượt làm ngừng booking, RabbitMQ, payment và máy chủ email giữa lúc đặt vé, rồi kiểm tra hệ thống tự phục hồi.
