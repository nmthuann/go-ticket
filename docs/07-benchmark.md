# 07 – Benchmark với JMeter

## 1. Vì sao không commit JMeter?

Bản cài JMeter (~2.600 file, nhiều jar) là công cụ bên thứ ba, ai cũng tải được → làm repo nặng, khó review.
Repo chỉ giữ **test plan** (`benchmark/plans/*.jmx`) và tài liệu; bản cài + kết quả chạy đã nằm trong `.gitignore`.

## 2. Cài đặt

1. Tải Apache JMeter 5.6.x tại https://jmeter.apache.org/download_jmeter.cgi
2. Giải nén vào `benchmark/jemeter/` (đúng tên thư mục để các lệnh dưới chạy được).

## 3. Chạy test plan

Luôn chạy **non-GUI** (`-n`) khi đo thật – GUI tốn rất nhiều tài nguyên.

```bash
# Windows dùng jmeter.bat
benchmark/jemeter/bin/jmeter -n -t benchmark/plans/go-ticket-load-test.jmx \
  -Jthreads=500 -JorderThreads=200 -Jrampup=10 -Jduration=60 \
  -JticketId=1 -Jlevel=4 \
  -l benchmark/results/run.jtl -e -o benchmark/results/report
```

| Tham số (`-J`) | Mặc định | Ý nghĩa |
|---|---|---|
| `host` / `port` | localhost / 1122 | Địa chỉ ứng dụng |
| `threads` | 200 | Số user ảo cho TG-01 (đọc chi tiết vé) |
| `orderThreads` | 100 | Số user ảo cho TG-02 (đặt vé) |
| `rampup` | 10 | Giây để tăng dần đủ số thread |
| `duration` | 60 | Giây chạy mỗi thread group |
| `ticketId` | 1 | Vé được test |
| `level` | 4 | Chiến lược trừ tồn kho (1–4) |

Hai thread group chạy **tuần tự** (đọc trước, đặt vé sau) để kết quả không ảnh hưởng nhau.
Báo cáo HTML: mở `benchmark/results/report/index.html`.

## 4. Kịch bản gợi ý

1. **So sánh cache**: đổi bản cache trong `TicketDetailAppServiceImpl` (Normal / Vip / Local / Refactor), chạy TG-01, so sánh throughput & p99.
2. **So sánh trừ tồn kho**: reset stock, chạy TG-02 lần lượt `-Jlevel=1..4`, sau đó kiểm tra:
   ```sql
   SELECT stock_available FROM vetautet.ticket_item WHERE id = 1;  -- phải >= 0
   ```
   Số request thành công phải bằng đúng số vé ban đầu − tồn kho cuối.
3. **Virtual thread**: bật/tắt `spring.threads.virtual.enabled`, bắn `/ticket/ping/java`.

## 5. Đọc kết quả

| Chỉ số | Ý nghĩa |
|---|---|
| Throughput | req/s hệ thống xử lý được |
| Average / Median | Độ trễ trung bình / trung vị |
| 90th / 95th / 99th pct | 90/95/99% request nhanh hơn giá trị này – **quan trọng hơn average** |
| Error % | Tỉ lệ lỗi (ở TG-02, "hết vé" là kết quả đúng nhưng JMeter vẫn coi 200 OK là thành công) |

Kết hợp với Grafana (xem [04-monitoring.md](04-monitoring.md)) để tìm nút thắt: CPU app, Hikari pending, MySQL lock wait, Redis.
