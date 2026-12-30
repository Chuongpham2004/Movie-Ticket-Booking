# Triển khai

Merge vào `main` sẽ tự deploy lên VPS. Không cần thao tác tay.

```mermaid
flowchart LR
    M[Merge vào main] --> CI[Test, quét, E2E]
    CI --> P[Đẩy image lên GHCR]
    P --> B[Backup database]
    B --> D[Chạy bản mới]
    D --> S{Smoke test}
    S -- đạt --> L[Bản mới phục vụ]
    S -- lỗi --> R[Quay về bản trước, workflow báo đỏ]
```

Image đưa lên VPS chính là image đã được quét và test trong CI. VPS không build gì.

## Chỉ build và deploy phần thay đổi

Mỗi image có tag `src-<hash>`, tính từ các file đã commit tạo ra nó (`infra/scripts/image-tags.sh`). Tag đã có trên GHCR nghĩa là service đó không đổi: CI không test, build hay quét lại, và Compose trên VPS giữ nguyên container đang chạy.

| Thay đổi | Test, build, quét | Khởi động lại trên VPS |
|---|---|---|
| `services/<tên>/` | Service đó | Service đó |
| `frontend/`, `infra/web/` | `web` | `web` |
| `libs/messaging/`, `contracts/events/` | booking, notification, payment, schedule | Bốn service đó |
| `libs/web/`, `build-logic/`, `gradle/`, `service.Dockerfile` | Mọi service Java | Mọi service Java |
| Phần còn lại của `infra/` | Không build image nào | Container có cấu hình Compose đổi; Nginx nạp lại cấu hình |
| Chỉ `docs/` hoặc file `.md` | Không | Không deploy |

Smoke test và E2E vẫn chạy trên cả hệ thống, vì chúng kiểm tra các service làm việc với nhau; image không đổi được kéo từ GHCR về. Bản phát hành vẫn tên `sha-<commit>` và ghi rõ tag của từng image, nên rollback vẫn đưa cả hệ thống về đúng bản đó.

Cái giá: image không đổi thì không được quét lại và không nhận bản vá mới của image nền. Muốn build lại tất cả, sửa một dòng chú thích trong `infra/scripts/build-images.sh`.

## Chuẩn bị một lần

**Trên VPS**, bằng tài khoản `deployer`: chạy `sudo bash server-setup.sh` (file nằm ở `infra/scripts/`). Script tạo 4 GB swap, đặt tham số kernel và lịch backup lúc 19:30 UTC hằng ngày.

Cổng 22, 80 và 443 phải mở từ Internet. Cổng 80 cần cho việc cấp và gia hạn chứng chỉ.

**Trên GitHub**, trong environment `production`:

| Tên | Loại | Nội dung |
|---|---|---|
| `VPS_HOST` | Secret | Địa chỉ IPv4 của VPS |
| `VPS_SSH_KEY` | Secret | Private key chỉ dùng cho CI |
| `VPS_KNOWN_HOSTS` | Secret | Khóa của máy chủ, lấy bằng `ssh-keyscan` và đối chiếu trên VPS |
| `VPS_USER`, `VPS_PORT` | Variable, không bắt buộc | Mặc định `deployer` và `22` |
| `PUBLIC_DOMAIN` | Variable, không bắt buộc | Tên miền của trang, hiện là `chieubong.tech`. Bỏ trống thì dùng địa chỉ IP |
| `CLOUDFLARE_ONLY` | Variable, không bắt buộc | `true`: cổng 80 và 443 chỉ nhận kết nối từ Cloudflare (xem phần proxy bên dưới) |

Tài khoản `deployer` thuộc nhóm `docker` nên có quyền tương đương root. Ai có key của CI là có toàn quyền trên VPS.

## Rollback

- **Tự động:** bản mới không khỏe hoặc không qua smoke test thì bản trước được bật lại.
- **Bằng tay:** GitHub → Actions → Rollback → Run workflow. Để `previous`, hoặc nhập `sha-<commit>` của một trong năm bản gần nhất.

Rollback không đổi lại cấu trúc database. Vì vậy mỗi migration phải để bản trước vẫn chạy được: thêm cột mới trước, và chỉ xóa cột cũ ở một bản sau.

## HTTPS

Trang chạy tại <https://chieubong.tech>. DNS nằm ở Cloudflare: hai bản ghi A, `chieubong.tech` và `www.chieubong.tech`, trỏ về IP của VPS, để chế độ **Proxied**: khách đi qua Cloudflare, và VPS chỉ nhận kết nối từ Cloudflare (xem phần proxy bên dưới).

Container `certbot` xin chứng chỉ Let's Encrypt cho cả hai tên, hạn 90 ngày, và tự gia hạn khi còn 30 ngày. Nginx tự nạp chứng chỉ mới trong vòng 30 giây. Prometheus báo **CertificateExpiring** khi chứng chỉ còn dưới hai ngày.

Mọi địa chỉ khác đều dẫn về một chỗ:

| Truy cập | Kết quả |
|---|---|
| `http://` với tên miền | Chuyển sang `https://chieubong.tech` |
| `https://www.chieubong.tech` | Chuyển sang `https://chieubong.tech` |
| `https://<IP>` | Bị cắt kết nối, vì `CLOUDFLARE_ONLY` đang bật |

Khi variable `PUBLIC_DOMAIN` trống, hệ thống quay về chứng chỉ cấp cho địa chỉ IP, hạn khoảng sáu ngày. Rollback về một bản trước ngày có tên miền cũng vậy: chứng chỉ tên miền vẫn dùng được đến khi certbot của bản cũ gia hạn chứng chỉ IP và ghi đè nó, sau vài ngày.

### Proxy của Cloudflare

Khi bật proxy (đám mây cam), khách nói chuyện với Cloudflare, còn Cloudflare nói chuyện với VPS. Chứng chỉ Let's Encrypt trên VPS vẫn cần, và vẫn tự gia hạn được, không phải tắt proxy:

- Let's Encrypt hỏi `http://chieubong.tech/.well-known/acme-challenge/...`; Cloudflare chuyển câu hỏi về VPS. Nếu Cloudflare đổi sang HTTPS trước (**Always Use HTTPS**), Nginx cũng trả lời đường dẫn đó trên cổng 443.
- Nginx lấy địa chỉ thật của khách từ header `CF-Connecting-IP`, nhưng chỉ khi request đến từ dải IP của Cloudflare (`infra/nginx/https/cloudflare.conf`). Nhờ vậy giới hạn tốc độ vẫn tính cho từng khách, và log vẫn ghi đúng địa chỉ. Ai gửi header đó thẳng vào VPS thì bị bỏ qua.

Thứ tự bật, trong trang của tên miền trên Cloudflare:

1. **SSL/TLS → Overview:** chọn **Full (strict)**. Chế độ **Flexible** làm trang chuyển hướng vòng tròn; **Full** không kiểm tra chứng chỉ của VPS.
2. **SSL/TLS → Edge Certificates:** bật **Always Use HTTPS**.
3. **Speed → Optimization** (hoặc **Settings**): tắt **Rocket Loader**. **Scrape Shield:** tắt **Email Address Obfuscation**. Cả hai chèn script vào trang, và CSP của trang sẽ chặn chúng.
4. **DNS → Records:** đổi `chieubong.tech` và `www` sang **Proxied**.
5. Kiểm tra: `curl -sI https://chieubong.tech | grep -i '^server'` trả về `cloudflare`.

Tắt proxy: nếu `CLOUDFLARE_ONLY` đang là `true`, tắt nó trước (xem dưới), rồi mới đổi bản ghi về **DNS only**.

Dải IP của Cloudflare hiếm khi đổi, nhưng nên đối chiếu `cloudflare.conf` với <https://www.cloudflare.com/ips/> vài tháng một lần. Danh sách `CLOUDFLARE_ONLY` dùng chính file này, nên sửa một chỗ là đủ.

#### Chỉ nhận kết nối từ Cloudflare

Khi proxy bật, IP của VPS không còn trong DNS, nhưng ai biết IP (từ lịch sử DNS chẳng hạn) vẫn vào thẳng được, không qua Cloudflare. Variable `CLOUDFLARE_ONLY=true` của environment `production` chặn đường này: Nginx cắt ngay mọi kết nối tới cổng 80 và 443 không đến từ dải IP của Cloudflare hay từ chính VPS (smoke test, Prometheus). Kẻ lạ không nhận được trang, mã lỗi hay header nào. Nginx xét địa chỉ của kết nối, không xét header `CF-Connecting-IP`, nên giả header không qua được.

Chặn ở Nginx chứ không ở firewall, vì Docker mở cổng bằng luật iptables của riêng nó, đi vòng qua `ufw`. Kết nối TCP vẫn được nhận rồi mới bị cắt, và người lạ vẫn có thể thấy chứng chỉ (lộ tên miền), nhưng không lấy được gì khác.

- Bật: `gh variable set CLOUDFLARE_ONLY --env production --body true`, rồi deploy (merge, hoặc chạy lại workflow CD).
- Tắt khi cần đổi về **DNS only**, trước khi đổi DNS: `gh variable set CLOUDFLARE_ONLY --env production --body false` rồi deploy. Gấp thì làm thẳng trên VPS, có hiệu lực sau khoảng một phút:
  ```bash
  cd ~/cinema && CLOUDFLARE_ONLY=false bash deploy.sh "$(cat releases/current)"
  ```
  Lần deploy sau từ GitHub sẽ dùng lại giá trị của variable, nên nhớ sửa cả variable.

Quên tắt mà đã về **DNS only** thì trang không vào được, và Let's Encrypt cũng không gia hạn được chứng chỉ.

## Trên VPS

Mọi thứ nằm trong `~/cinema`: `.env` (mật khẩu, tự sinh), `infra/`, `releases/`, `backups/`.

```bash
cd ~/cinema
alias dc='docker compose --env-file .env -f infra/compose/compose.yaml -f infra/compose/compose.prod.yaml'
dc ps                        # trạng thái
dc logs -f booking-service   # log
cat releases/history.log     # lịch sử deploy
bash infra/scripts/backup.sh # backup ngay
```

Backup hiện nằm cùng ổ đĩa với database. Nó cứu được khi xóa nhầm dữ liệu, không cứu được khi hỏng VPS.

### Khôi phục từ backup

```bash
bash infra/scripts/restore.sh backups/<file>.sql.gz          # diễn tập, không thay đổi gì
bash infra/scripts/restore.sh --apply backups/<file>.sql.gz  # khôi phục thật
```

Diễn tập nạp file vào một PostgreSQL tạm không có mạng, rồi in số bảng, số dòng và phiên bản migration của từng database. Nên chạy sau mỗi lần đổi cách backup, và định kỳ với bản backup mới nhất.

`--apply` chạy diễn tập trước, backup dữ liệu hiện tại, dừng các service (trang web trả `502` trong lúc đó), thay toàn bộ database, chạy lại service và smoke test. Sự kiện còn nằm trong RabbitMQ lúc khôi phục có thể không khớp với dữ liệu cũ; booking đang chờ thanh toán sẽ hết hạn và nhả ghế như bình thường.

Mailpit và RabbitMQ chỉ mở trên `127.0.0.1` của VPS. Trong Bitvise, tạo mục C2S với cổng đích `8025` hoặc `15672` để xem.

### Captcha khi đăng nhập và đăng ký

Trang đăng nhập và đăng ký dùng Cloudflare Turnstile. Khi chưa có khóa, captcha tắt và hai trang chạy như cũ; máy local và CI luôn ở trạng thái này.

1. Trên Cloudflare, vào **Turnstile → Add widget**. Đặt tên, thêm hostname `chieubong.tech` (nếu dùng cả `www` thì thêm cả `www.chieubong.tech`), chọn chế độ **Managed**. Cloudflare cho hai khóa: **Site Key** (công khai) và **Secret Key** (bí mật).
2. Trên VPS, thêm hai dòng vào `~/cinema/.env` (`nano ~/cinema/.env`):
   ```
   TURNSTILE_SITE_KEY=<Site Key>
   TURNSTILE_SECRET=<Secret Key>
   ```
3. Chạy lại identity-service: `dc up -d identity-service`. Trang web hỏi khóa công khai lúc mở, nên không cần deploy lại.

Tắt captcha: xóa giá trị `TURNSTILE_SECRET` rồi chạy lại lệnh ở bước 3.

Mỗi token chỉ dùng được một lần, và chỉ cho đúng form đã tạo ra nó: token của trang đăng ký không mở được trang đăng nhập. Vì vậy sau khi đăng ký, trang hỏi xác minh thêm một lần để đăng nhập. Khi không hỏi được Cloudflare, identity-service từ chối với mã `503 CAPTCHA_UNAVAILABLE` thay vì cho qua. Để hỏi được, identity-service được nối thêm vào mạng `edge`, mạng duy nhất ra được Internet.

## Giới hạn

Các service được cập nhật lần lượt. Mỗi service ngừng khoảng 15–20 giây khi đến lượt, vì chỉ có một bản chạy trên một VPS; các service khác vẫn phục vụ.
