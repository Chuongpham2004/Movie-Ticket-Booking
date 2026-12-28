# Kịch bản demo

Sáu kịch bản bắt buộc ở mục 8 của đề cương, xếp trong khoảng 21 phút. Bảng rủi ro ở mục 9: [risks.md](risks.md).

Một lần merge mất khoảng 11 phút mới lên VPS, có lần 15 phút: CI và đẩy image 7 phút, deploy 4 phút. Vì vậy PR được merge sớm, và phần khác diễn ra trong lúc chờ.

## Diễn tập trước một ngày

1. **Tạo suất chiếu.** Trang chỉ bán suất chưa bắt đầu. Xem trước rồi tạo:

   ```bash
   python infra/scripts/demo-showtimes.py https://chieubong.tech --days 3 --dry-run
   python infra/scripts/demo-showtimes.py https://chieubong.tech --days 3
   ```

   Script hỏi access token của quản trị viên; cách lấy ghi ở đầu file.
2. **Tải Kibana về VPS** (khoảng 2,6 GB, chỉ một lần), rồi bật thử:

   ```bash
   cd ~/cinema
   alias mon='docker compose --env-file .env -f infra/monitoring/compose.yaml --profile kibana'
   mon pull kibana && mon up -d --wait kibana kibana-setup
   ```

3. **Tập rollback tự động** và giữ link lần chạy làm minh chứng. Tạo PR đổi `ssl_protocols TLSv1.2 TLSv1.3;` thành `ssl_protocols TLSv1.4;` trong `infra/nginx/https/server.conf`, rồi merge. CI chỉ chạy HTTP nên vẫn xanh; trên VPS `nginx -t` từ chối. Kết quả cần thấy: job Deploy đỏ, có dòng `Going back to sha-...`, `history.log` thêm `failed` và `restored`, trang vẫn chạy. Sau đó merge PR revert.
4. **Chuẩn bị hai PR**, chưa merge:
   - **PR đỏ:** trong `BookingSagaIntegrationTests` đổi `210_000` thành `200_000`.
   - **PR chậm:** thêm `Thread.sleep(1500)` vào đầu `MovieController.search` (method cần `throws InterruptedException`). CI phải xanh.

5. **Chạy lại CI của hai PR trong ngày demo** (Actions → Re-run all jobs). Trivy cập nhật danh sách lỗ hổng mỗi ngày, nên một PR hôm qua xanh hôm nay có thể đỏ dù code không đổi. Ngày 28/12/2026 đã gặp đúng chuyện này với Tomcat (CVE-2026-118028).

## Trước giờ demo 15 phút

- Bật Kibana trên VPS. Mở SSH tunnel tới cổng 5601 và 8025.
- Mở sẵn các tab: trang web (khách, cửa sổ ẩn danh), trang quản trị → **Hệ thống**, GitHub Actions, hai PR, Kibana, Mailpit, terminal SSH.
- Trên máy: bật hệ thống, chạy `e2e-test.sh` một lần để `risk-test.py` có suất để thử. Đóng bớt ứng dụng, vì cả hệ thống cần khoảng 3 GB RAM.
- Đặt thử một vé trên trang thật.

## Trình tự

| Phút | Việc | Mục đề cương |
|---|---|---|
| 0 | Giới thiệu kiến trúc | 5 |
| 2 | PR đỏ bị chặn | 8.1 |
| 4 | Merge PR chậm, để CD chạy | 8.2 |
| 4:30 | Dừng payment-service, chờ cảnh báo, khôi phục | 8.5 |
| 9 | Đặt vé, xem metrics, tìm log theo mã truy vết | 8.3, 8.4 |
| 11 | Chạy bài kiểm rủi ro trên máy | 9 |
| 15 | Bản mới đã lên VPS | 8.2 |
| 16 | Thấy bản mới chậm, rollback | 8.6 |
| 20 | Kết | |

Phải khôi phục payment-service **trước phút 10**. Từ khoảng phút 11 CD thay từng service, mỗi service ngừng khoảng 15–20 giây, nên không đặt vé trong lúc đó.

### Phút 0: kiến trúc

Mở sơ đồ trong [architecture.md](architecture.md). Nói ba ý: mỗi service một database; đặt vé là saga do booking điều phối; sự kiện đi qua outbox nên RabbitMQ ngừng cũng không mất.

### Phút 2: CI chặn thay đổi không đạt

1. Mở PR đỏ: **Build and test** đỏ, **ci-gate** đỏ, nút merge bị khóa.
2. Mở artifact `test-reports`, chỉ ra test hỏng.

> "Test giữ đúng số tiền của đơn. Đổi sai một con số là không merge được."

### Phút 4: merge

Merge PR chậm. Mở workflow **CD** vừa chạy, rồi chuyển sang phần tiếp theo.

> "Bản này có một lỗi mà test không thấy. Em sẽ quay lại khi nó lên máy chủ."

### Phút 4:30: một service ngừng

```bash
cd ~/cinema
alias dc='docker compose --env-file .env -f infra/compose/compose.yaml -f infra/compose/compose.prod.yaml'
dc stop payment-service
```

1. Ở cửa sổ khách: giữ ghế vẫn được, bấm thanh toán nhận lỗi. Chép lại **Mã truy vết**.
2. Dashboard **Tổng quan**: còn 6/7 service.
3. Trong lúc chờ, Kibana lọc `compose_service : "nginx" and http.response.status_code : 502`.
4. Sau khoảng một phút rưỡi: cảnh báo **ServiceDown** trên dashboard, email trong Mailpit.
5. `dc start payment-service`, chờ khoảng 20 giây. Thanh toán lại booking đang giữ: thành công.

> "Khách không mất ghế, vì booking giữ dữ liệu riêng và lệnh tạo thanh toán nằm chờ trong RabbitMQ."

### Phút 9: metrics và mã truy vết

1. Khách đặt một vé thành công, và một vé chọn **Giả lập thanh toán lỗi**. Dashboard **Đặt vé và saga** tăng sau 15–30 giây.
2. DevTools → Network → request `POST /api/v1/payments/.../confirm` → chép header `X-Correlation-ID`.
3. Kibana → Discover: `correlationId : "<mã>"`, cột `compose_service` và `message`. Thấy đường đi nginx → payment → booking → notification.

### Phút 11: rủi ro kỹ thuật

Trên máy, chạy `python infra/scripts/risk-test.py` (khoảng 50 giây) và giải thích từng mục khi nó hiện ra. Nếu còn thời gian, mở bảng trong [risks.md](risks.md).

> "30 người bấm cùng lúc vào một ghế: đúng một người được, 29 người nhận thông báo ghế đã có người."

### Phút 15: bản mới trên VPS

1. CD xanh: smoke test chạy trên VPS ở bước cuối của job Deploy.
2. Trang Packages của repo: image gắn tag `sha-<commit>`.
3. `tail -3 ~/cinema/releases/history.log`.

### Phút 16: rollback

1. Tạo lưu lượng:

   ```bash
   for i in $(seq 60); do curl -s -o /dev/null -w '%{time_total}\n' https://chieubong.tech/api/v1/movies; sleep 1; done
   ```

   Mỗi request mất hơn 1,5 giây. Dashboard **Từng service** → movie-service: p95 vượt 1 giây.
2. GitHub → Actions → **Rollback** → `previous`. Mất hơn 3 phút; movie-service được thay sau khoảng 1 phút 45 giây, nên trang hết chậm trước khi workflow xong. Vài dòng `502` lúc đó là service đang được thay.
3. Trong lúc chờ, mở lần chạy đã tập hôm trước: bản lỗi bị `nginx -t` từ chối và hệ thống **tự** quay về.
4. Chạy lại lệnh ở bước 1: thời gian trở lại bình thường. `history.log` có dòng deploy bản cũ.

> "Có hai lớp: lỗi smoke test thấy được thì tự quay về, lỗi chỉ metrics thấy được thì bấm một nút."

**Sau buổi demo:** revert PR chậm, nếu không lần deploy sau lại mang lỗi lên.

## Khi có trục trặc

| Trục trặc | Làm gì |
|---|---|
| CD chậm hơn 11 phút | Kéo dài phần rủi ro và hỏi đáp; mở lần chạy CD trước đó để giải thích từng bước |
| Mất mạng hoặc VPS lỗi | Demo trên máy: `http://localhost:8080`, có đủ đặt vé, Mailpit và `risk-test.py` |
| Kibana không lên | `docker logs` lọc theo mã truy vết: `dc logs --since 10m \| grep <mã>` |
| Cảnh báo chưa đến | Chờ đủ hai phút; xem trạng thái ở Prometheus cổng 9090, mục Alerts |

## Câu hỏi thường gặp

- **Sao không khóa ghế bằng Redis?** PostgreSQL đã khóa được từng dòng trong cùng transaction với booking, không thêm một chỗ có thể lệch dữ liệu.
- **Thanh toán xong đúng lúc hết hạn thì sao?** Ghế còn giữ thì khách được vé. Ghế đã nhả thì hoàn tiền, không lấy lại ghế.
- **Sự kiện gửi hai lần?** Mã sự kiện nằm trong `processed_message`, và saga chỉ đổi trạng thái khi đang ở đúng bước.
- **Điểm yếu còn lại?** Một VPS và một PostgreSQL nên hỏng là ngừng hết; backup nằm cùng ổ đĩa; email cảnh báo nằm trên chính máy đang được theo dõi.

## Nếu thầy muốn xem thêm: hủy suất chiếu

1. Khách mua vé cho một suất.
2. Quản trị viên: **Suất chiếu** → **Hủy suất** → xác nhận.
3. Vé của khách đổi sang **Suất chiếu bị hủy**, rồi **Đã hoàn tiền** sau khoảng một giây. Email báo hủy đến Mailpit.
