# 02 – Chiến lược Cache

## 1. Cache-aside (Lazy loading)

```text
read(key):
  v = cache.get(key)
  if v != null: return v          # cache hit
  v = db.get(key)                 # cache miss
  cache.set(key, v)
  return v
```

Đơn giản nhưng có 3 "bệnh kinh điển":

| Vấn đề | Mô tả | Cách chữa trong go-ticket |
|---|---|---|
| **Cache Penetration** (xuyên thủng) | Hỏi id **không tồn tại** → lần nào cũng miss → đập DB | Cache cả kết quả `null` (null-object) với **TTL 60s** (`TicketDetailCacheServiceRefactor.NOT_FOUND_TTL`). Nâng cao: Bloom filter |
| **Cache Breakdown** (sụp key nóng) | 1 key **hot** hết hạn → hàng nghìn request cùng xuống DB | **Distributed Lock (Redisson)**: chỉ 1 request được nạp lại, có **double-check** sau khi lấy lock |
| **Cache Avalanche** (tuyết lở) | **Rất nhiều key** hết hạn cùng lúc / Redis chết | TTL ngẫu nhiên (jitter), cache nhiều tầng (Local cache vẫn phục vụ khi Redis lỗi), warm-up trước sự kiện |

## 2. Multi-level cache

```text
Request ─► L1: Guava (trong JVM, ~ns, 5 phút) ─► L2: Redis (mạng, ~0.x ms) ─► Lock ─► MySQL (ms)
```

- **L1 – Local cache (Guava)**: nhanh nhất, không tốn mạng; nhưng mỗi instance một bản → có thể lệch nhau.
- **L2 – Redis**: dùng chung giữa các instance.
- Lớp code tiến hoá theo từng bước trong `TicketDetailCacheService`:
  - `getTicketDefaultCacheNormal` – cache-aside cơ bản
  - `getTicketDefaultCacheVip` – + Distributed Lock
  - `getTicketDefaultCacheLocal` – + Guava L1
- Bản đang dùng: `TicketDetailCacheServiceRefactor` – L1 + L2 + Lock + **version**.

## 3. Versioning để giảm sai lệch L1

Mỗi bản cache có `version = System.currentTimeMillis()` lúc nạp từ DB. Client gửi lại version nó đang có:

| Điều kiện | Hành động |
|---|---|
| `version == null` hoặc `version <= version L1` | Trả từ L1 (L1 không cũ hơn client) |
| `version > version L1` | Client đã thấy dữ liệu mới hơn (từ instance khác) → bỏ qua L1, đọc L2, cập nhật L1 |

## 4. Distributed Lock với Redisson

```java
RedisDistributedLocker locker = redisDistributedService.getDistributedLock("PRO_LOCK_KEY_ITEM" + id);
try {
    if (!locker.tryLock(1, 5, TimeUnit.SECONDS)) return null; // chờ tối đa 1s, tự nhả sau 5s
    // double-check cache -> query DB -> set cache
} finally {
    locker.unlock(); // chỉ nhả nếu chính thread này đang giữ
}
```

Vì sao dùng **Redisson** thay vì tự viết `SET key val NX PX` + Lua?
- **Watchdog**: tự gia hạn lock khi không truyền leaseTime (tránh hết hạn khi xử lý lâu).
- **Reentrant**: cùng thread lock nhiều lần được.
- Unlock an toàn: chỉ owner mới unlock được (so khớp UUID + threadId bằng Lua bên trong).
- Có sẵn RedLock, FairLock, ReadWriteLock, Semaphore...

## 5. Invalidate khi dữ liệu đổi

`orderTicketByUser` xoá L1 + L2 sau khi có đơn → lần đọc sau lấy dữ liệu mới (**Cache-aside + delete on write**).
Lưu ý: L1 ở **các instance khác** vẫn giữ bản cũ tới khi hết hạn (5 phút) → cần Redis Pub/Sub hoặc Kafka để broadcast invalidate nếu yêu cầu nhất quán cao hơn.

## 6. Serialization trong Redis

`RedisConfig` dùng `GenericJacksonJsonRedisSerializer` (Jackson 3), **không bật default typing** (`@class`) để tránh lỗ hổng
polymorphic deserialization. Đổi lại, giá trị đọc lên là `Map` và `RedisInfraServiceImpl#getObject` convert về class đích.
Kết quả: dữ liệu trong Redis là JSON thuần, đọc được bằng `redis-cli`.

## 7. Các key Redis

| Key | Giá trị | Dùng bởi |
|---|---|---|
| `PRO_TICKET:ITEM:{id}` | `TicketDetailCache` (version + detail) | `TicketDetailCacheServiceRefactor` |
| `PRO_TICKET:ITEM_RAW:{id}` | `TicketDetail` | `TicketDetailCacheService` (bản demo) |
| `PRO_TICKET:STOCK:{id}` | số nguyên tồn kho | `StockOrderCacheService` (Lua) |
| `PRO_LOCK_KEY_ITEM{id}` | Redisson lock (hash) | Distributed Lock |
