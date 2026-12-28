# Kiểm thử rủi ro kỹ thuật

Sáu rủi ro ở mục 9 của đề cương. Mỗi rủi ro có cách xử lý trong code và một bài kiểm chạy trên hệ thống thật.

```bash
bash infra/scripts/e2e-test.sh http://localhost:8080   # tạo một suất đang bán
python infra/scripts/risk-test.py                      # sáu rủi ro, khoảng một phút
python infra/scripts/resilience-test.py                # làm ngừng từng service, khoảng hai phút
```

Hai script Python sửa dữ liệu và dừng container, nên chỉ chạy trên máy, không chạy trên VPS.

## Kết quả ngày 28/12/2026

| Rủi ro | Cách xử lý | Đã kiểm thế nào | Kết quả |
|---|---|---|---|
| 1. Hai người cùng chọn một ghế | Khóa dòng ghế `FOR UPDATE` theo thứ tự `seat_id`, trong một transaction | 30 request cùng lúc cho một ghế; 20 request cho hai ghế theo thứ tự ngược nhau | 1 thành công, 29 nhận `409`; lần hai 1 và 19, không deadlock |
| 2. Ghế không được giải phóng khi thanh toán thất bại | Saga nhả ghế khi có `payment.failed`; bộ quét nhả ghế quá hạn | Cho thanh toán lỗi; đẩy hạn giữ ghế về hiện tại | Ghế trống lại sau 1 giây; trả tiền sau đó nhận `409` |
| 3. Sự kiện thanh toán đến trễ hoặc lặp | Bảng `processed_message`, saga kiểm tra trạng thái, hoàn tiền khi ghế đã nhả | Phát lại `payment.succeeded` cùng mã và khác mã; phát sự kiện sau khi booking hết hạn | Một vé, một email; tiền trễ được hoàn, ghế không bị lấy lại |
| 4. Lộ secret hoặc thông tin nhạy cảm | `.env` không vào Git, GitHub Secrets, log không ghi token và email | Tìm 16 giá trị bí mật trong log của mọi container; gitleaks quét toàn bộ lịch sử commit; tìm 13 secret trong log của VPS | Không thấy giá trị nào |
| 5. Không kiểm tra sau triển khai | `deploy.sh` chạy smoke test, lỗi thì quay về bản trước | Chạy smoke test khi hệ thống khỏe và khi movie-service ngừng; deploy một bản lỗi thật lên VPS | Đạt 18 mục khi khỏe, báo lỗi khi hỏng; VPS tự quay về bản trước sau 12 giây |
| 6. Dashboard không phản ánh hệ thống thực | Mọi panel đọc Prometheus | So số Prometheus đếm được với số việc script đã làm; chạy mọi truy vấn trên VPS | Khớp chính xác; 34/34 panel đọc Prometheus |

`risk-test.py`: 34 mục đạt, 0 lỗi, 47 giây. `resilience-test.py`: mọi mục đạt.

Kiểm thêm trong cùng ngày:

- Collection Postman: 54 phép kiểm đạt.
- Cảnh báo thật trên máy: dừng `cinema-service`, **ServiceDown** nổ sau 92 giây, email đến Mailpit sau 106 giây.
- Diễn tập khôi phục trên VPS với bản backup mới nhất: đủ bảy database, 8 giây.
- Rollback tự động trên VPS: PR #17 cố ý đặt `ssl_protocols` thành giá trị `TLSv1.4` không tồn tại. CI xanh, nhưng `nginx -t` trên VPS từ chối; `history.log` ghi `failed` lúc 04:04:36 UTC và `restored` lúc 04:04:48 UTC. Trang được gọi thử 95 lần trong suốt [lần chạy CD đó](https://github.com/Chuongpham2004/Movie-Ticket-Booking/actions/runs/52220742333), lần nào cũng trả `200`. PR #18 hoàn tác bản lỗi.
- Rollback bằng tay trên VPS: chạy workflow **Rollback** với `previous`, [xong sau 3 phút 11 giây](https://github.com/Chuongpham2004/Movie-Ticket-Booking/actions/runs/52230889677). Gọi thử khoảng 2 giây một lần: trang chủ không ngừng; phim và rạp trả `502` khoảng 15–17 giây, lịch chiếu khoảng 18–20 giây, khi service đó đến lượt thay.

## Những gì bài kiểm chưa chứng minh

- Hạn giữ ghế 5 phút được đẩy sớm bằng SQL, không chờ đủ 5 phút.
- Trong `risk-test.py`, sự kiện trả tiền trễ được phát tay. `resilience-test.py` tạo lại tình huống này bằng cách dừng booking và RabbitMQ thật.
- Buổi tập rollback chỉ thử một cấu hình bị chặn trước khi service nào được thay. Trường hợp service mới đã chạy rồi mới hỏng chưa thử trên VPS.
- Lần rollback bằng tay chuyển giữa hai bản có code giống nhau, nên chỉ chứng minh cơ chế và thời gian. Thời gian ngừng của đặt vé, thanh toán và đăng nhập chưa đo riêng.
- `restore.sh --apply` chưa chạy trên VPS.
- Đây không phải kiểm thử tải: 30 request cùng lúc đủ để kiểm khóa ghế, không cho biết hệ thống chịu được bao nhiêu khách.
