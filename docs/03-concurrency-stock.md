# 03 – Đồng thời & trừ tồn kho (Race condition, Lock, CAS, Lua)

## 1. Race condition – vì sao bán vượt?

```text
Thread A: đọc stock = 1
Thread B: đọc stock = 1
Thread A: 1 >= 1 → ghi stock = 0  → bán 1 vé
Thread B: 1 >= 1 → ghi stock = 0  → bán thêm 1 vé  ❌ (2 vé cho 1 chỗ)
```

Nguyên nhân: **check-then-act** gồm 2 bước rời nhau (đọc rồi ghi), ở giữa có thể bị chen.
`StockOrderCacheService#decreaseStockCache` giữ lại để demo lỗi này (GET rồi SET riêng lẻ trên Redis).

Giải pháp chung: làm cho **đọc–so sánh–ghi trở thành nguyên tử** (atomic), hoặc **khoá** để chỉ 1 người làm tại một thời điểm.

## 2. Level 1 – Conditional atomic UPDATE

```sql
UPDATE ticket_item
SET stock_available = stock_available - :q, updated_at = NOW()
WHERE id = :id AND stock_available >= :q;
-- rows affected = 1 → thành công, 0 → hết hàng
```

InnoDB khoá dòng (row lock) trong lúc UPDATE → điều kiện và phép trừ thực hiện nguyên tử. Không bao giờ âm.
Nhược: mọi request đều phải xuống DB và xếp hàng chờ cùng 1 row lock (**hot row**).

## 3. Level 2 – Pessimistic Lock (bi quan)

> "Chắc chắn sẽ có người tranh, khoá trước cho chắc."

```sql
BEGIN;
SELECT * FROM ticket_item WHERE id = :id FOR UPDATE;  -- khoá dòng tới khi COMMIT
-- kiểm tra stock >= q trong Java
UPDATE ticket_item SET stock_available = ... WHERE id = :id;
COMMIT;
```

Trong code: `@Lock(LockModeType.PESSIMISTIC_WRITE)` ở `TicketOrderJpaMapper#findByIdForUpdate`, gọi trong method `@Transactional`.
Nhược: giữ lock suốt transaction (gồm cả logic Java) → throughput thấp nhất, rủi ro **deadlock** nếu khoá nhiều dòng không theo thứ tự.

## 4. Level 3 – Optimistic Lock & CAS (lạc quan)

> "Hiếm khi tranh, cứ làm, lúc ghi mới kiểm tra có ai đổi chưa."

### CAS – Compare-And-Swap / Compare-And-Set

Ý tưởng gốc từ CPU (lệnh `CMPXCHG`), Java có `AtomicInteger.compareAndSet(expected, new)`:

```text
CAS(V, expected, new):
  nếu V == expected: V = new, trả true
  ngược lại:         không làm gì, trả false   → caller tự retry
```

Áp dụng vào DB:

```sql
UPDATE ticket_item
SET stock_available = :old - :q
WHERE id = :id AND stock_available = :old;   -- "so sánh" + "gán" trong 1 câu
```

`TicketOrderAppServiceImpl#decreaseStockLevel3CAS` đọc `old`, thử CAS, thất bại thì **retry tối đa 3 lần**.

| | Pessimistic | Optimistic / CAS |
|---|---|---|
| Khoá khi đọc | Có | Không |
| Tranh chấp thấp | Tốn chi phí khoá vô ích | **Rất nhanh** |
| Tranh chấp cao (flash sale) | Xếp hàng nhưng chắc chắn | **Nhiều lần thất bại / retry**, tốn CPU |

### Vấn đề ABA

Giá trị đổi A → B → A giữa lúc đọc và CAS → CAS vẫn thành công dù đã có thay đổi.
Với tồn kho chỉ giảm thì không gặp; tổng quát nên dùng cột **version** tăng dần:

```sql
UPDATE ... SET stock = :newStock, version = version + 1 WHERE id = :id AND version = :oldVersion;
```

(JPA hỗ trợ sẵn bằng `@Version`.)

## 5. Level 4 – Redis Lua: chặn trước khi chạm DB

Redis thực thi lệnh **đơn luồng**, và **cả một Lua script chạy nguyên tử** – không lệnh nào chen vào giữa:

```lua
local stock = tonumber(redis.call('GET', KEYS[1]))
if (stock == nil) then return -1 end          -- chưa warm-up
local quantity = tonumber(ARGV[1])
if (stock >= quantity) then
  redis.call('DECRBY', KEYS[1], quantity)
  return 1                                     -- giữ chỗ thành công
end
return 0                                       -- hết hàng
```

Luồng: Redis giữ chỗ → DB trừ thật (Level 1) → nếu DB thất bại thì **bù trừ (compensation)** `INCRBY` trả lại Redis.

Hiệu quả: 1.000 vé, 100.000 request → ~99.000 request bị loại ngay ở Redis (micro-giây), DB chỉ nhận ~1.000 UPDATE.

Kiểm chứng: 700 request đồng thời (64 luồng) vào vé còn 496 → DB = 0, Redis = 0.

### Lua vs Redisson lock cho tồn kho?
- Lock: mỗi request phải lấy/nhả lock (≥ 2 round-trip), tuần tự hoá toàn bộ.
- Lua: 1 round-trip, không cần lock vì bản thân script đã nguyên tử → **Lua thắng** cho counter đơn giản.
- Redisson phù hợp khi vùng tranh chấp là **một đoạn logic dài** (như nạp cache từ DB).

### Lưu ý
- **Warm-up** bắt buộc: `POST /order/{id}/warmup` hoặc `gtk.warmup.enabled=true`.
- Warm-up đọc **thẳng DB**, không qua local cache (giá trị cũ ghi đè Redis = bán vượt).
- Redis có thể lệch DB khi crash giữa chừng → cần job đối soát (reconcile) định kỳ, hoặc đưa ghi DB sang **Kafka** để retry bền vững.

## 6. Tổng kết lựa chọn

```text
Tranh chấp thấp  ──► Optimistic / CAS
Tranh chấp vừa   ──► Conditional UPDATE (Level 1)
Cần logic phức tạp trong vùng khoá ──► Pessimistic hoặc Distributed Lock
Flash sale (cực cao) ──► Redis Lua giữ chỗ + ghi DB (đồng bộ hoặc qua MQ)
```
