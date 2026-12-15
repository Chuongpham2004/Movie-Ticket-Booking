# Kịch bản demo

Sáu kịch bản bắt buộc trong mục 8 của đề cương. Chuẩn bị trước buổi demo:

- Mở sẵn: trang web (<https://chieubong.tech>), tab GitHub Actions, Kibana và Mailpit qua SSH tunnel (xem [observability.md](observability.md)).
- Đăng nhập trang web bằng tài khoản quản trị (`ADMIN_EMAIL` trong `~/cinema/.env`) ở một cửa sổ, và tài khoản khách ở cửa sổ ẩn danh.
- Bật Kibana trước khoảng một phút, vì nó khởi động chậm.

## 1. CI chặn thay đổi không đạt

1. Tạo nhánh, sửa một assertion cho sai, ví dụ trong `BookingSagaIntegrationTests` đổi `210_000` thành `200_000`.
2. Mở Pull Request. Job **Build and test** đỏ, **ci-gate** đỏ, nút merge bị khóa vì `main` bắt buộc `ci-gate`.
3. Mở artifact `test-reports` để chỉ ra test nào hỏng.
4. Sửa lại, push: mọi job xanh, PR merge được.

## 2. Merge, build image, đẩy GHCR, deploy

1. Merge một PR vào `main`.
2. Workflow **CD** chạy lại toàn bộ CI, rồi đẩy image gắn tag `sha-<commit>` lên GHCR (trang Packages của repo).
3. Job **Deploy** backup database, chạy bản mới, chạy smoke test trên VPS, rồi kiểm tra địa chỉ công khai và chứng chỉ.
4. Trên VPS: `cat ~/cinema/releases/history.log` cho thấy bản vừa deploy.

## 3. Request nghiệp vụ làm metrics thay đổi

1. Trang quản trị → **Hệ thống** → tab **Đặt vé và saga**, chọn khoảng 15 phút.
2. Ở cửa sổ khách: chọn phim, giữ ghế, thanh toán. Làm thêm một lần chọn **Giả lập thanh toán lỗi**.
3. Trong vòng khoảng 10 giây, biểu đồ booking theo trạng thái tăng ở `confirmed` và `payment_failed`.
4. Muốn thấy tranh ghế: hai cửa sổ cùng chọn một ghế rồi cùng bấm giữ. Một bên nhận thông báo ghế đã có người, và biểu đồ tranh ghế tăng.

## 4. Tìm mọi log của một request bằng Correlation ID

1. Làm một thao tác lỗi trên trang web, ví dụ giữ ghế vừa bị người khác giữ. Thông báo lỗi có dòng **Mã truy vết**.
2. Hoặc lấy mã của một request thành công trong DevTools → Network → header `X-Correlation-ID` của `POST /api/v1/payments/.../confirm`.
3. Kibana → Discover: `correlationId : "<mã>"`, thêm cột `compose_service` và `message`.
4. Với lần thanh toán sẽ thấy: nginx → payment → booking (nhận `payment.succeeded`) → notification (gửi email vé).

## 5. Một service ngừng: cảnh báo, phân tích, khôi phục

```bash
cd ~/cinema
alias dc='docker compose --env-file .env -f infra/compose/compose.yaml -f infra/compose/compose.prod.yaml'
dc stop payment-service
```

1. Khách vẫn giữ được ghế, nhưng bấm thanh toán nhận lỗi `502`. Ghế tự nhả sau 5 phút.
2. Dashboard **Tổng quan**: số service đang chạy giảm còn 6. Sau khoảng một phút có cảnh báo **ServiceDown**, email cảnh báo đến Mailpit.
3. Kibana: lọc `compose_service : "nginx"` và `http.response.status_code : 502` để thấy request nào bị ảnh hưởng.
4. Khôi phục: `dc start payment-service`. Sự kiện `payment.create` dồn trong RabbitMQ được xử lý ngay; cảnh báo tự tắt và có email báo đã hết.

Diễn tập tự động trên máy: `python infra/scripts/resilience-test.py`.

## 6. Deploy một bản lỗi có kiểm soát rồi rollback

**Rollback tự động.** Lỗi chỉ lộ ra trên VPS, CI không bắt được:

1. Tạo PR sửa `infra/nginx/https/server.conf`, ví dụ đổi `ssl_protocols TLSv1.2 TLSv1.3;` thành `ssl_protocols TLSv1.4;`. CI chỉ chạy HTTP nên vẫn xanh.
2. Merge. Trên VPS, `nginx -t` báo lỗi, script deploy bật lại bản đang chạy, và job Deploy đỏ với dòng `Going back to sha-...`.
3. `history.log` có thêm hai dòng: `failed` cho bản mới, rồi `restored` cho bản cũ. Trang web vẫn chạy suốt quá trình, vì các service chưa bị thay.
4. Revert PR đó.

**Rollback bằng tay.** Lỗi lọt qua test nhưng metrics thấy được:

1. Tạo PR thêm `Thread.sleep(1500)` vào đầu `MovieController.search`. Test vẫn xanh vì không test nào đo thời gian.
2. Merge, rồi tạo lưu lượng liên tục trong vài phút:

   ```bash
   while true; do curl -s -o /dev/null https://chieubong.tech/api/v1/movies; sleep 1; done
   ```

   Dashboard **Từng service** cho thấy p95 của movie-service vượt 1 giây; sau 5 phút có cảnh báo **SlowRequests**.
3. GitHub → Actions → **Rollback** → `previous`. Thời gian phản hồi trở lại bình thường.
4. Revert PR đó để lần deploy sau không mang lỗi quay lại.

## Ngoài sáu kịch bản: hủy suất chiếu

1. Khách mua vé cho một suất.
2. Quản trị viên: **Suất chiếu** → **Hủy suất** → xác nhận.
3. Vé của khách đổi sang **Suất chiếu bị hủy**, rồi **Đã hoàn tiền** sau khoảng một giây. Email báo hủy đến Mailpit.
4. Kibana theo Correlation ID của lần hủy thấy: schedule → booking → payment → booking → notification.
