# 06 – Resilience: Circuit Breaker, Rate Limiter, Virtual Threads

## 1. Circuit Breaker (cầu dao)

Khi một phụ thuộc (DB, service khác) chậm/chết, cứ gọi tiếp sẽ làm cạn thread, kéo sập cả hệ thống (**cascading failure**).
Circuit Breaker "ngắt cầu dao" để **fail fast**.

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN: tỉ lệ lỗi >= failureRateThreshold (50%)<br/>trong slidingWindowSize (10) lần gọi
    OPEN --> HALF_OPEN: sau waitDurationInOpenState (5s)
    HALF_OPEN --> CLOSED: permittedNumberOfCallsInHalfOpenState (3) lần thử OK
    HALF_OPEN --> OPEN: vẫn lỗi
```

Cấu hình mẫu: instance `checkRandom` trong `application.yml`. Dùng:

```java
@CircuitBreaker(name = "checkRandom", fallbackMethod = "fallback")
public String callRemote() { ... }
```

Khi OPEN → ném `CallNotPermittedException` → `GlobalExceptionHandler` trả **503** `SERVICE_UNAVAILABLE`.

## 2. Rate Limiter

Giới hạn số request trong một chu kỳ để bảo vệ hệ thống khỏi quá tải / spam.

| Tham số | `backendA` | Ý nghĩa |
|---|---|---|
| `limitForPeriod` | 10 | Số permit mỗi chu kỳ |
| `limitRefreshPeriod` | 10s | Độ dài chu kỳ |
| `timeoutDuration` | 0 | Không chờ permit → từ chối ngay |

```java
@RateLimiter(name = "backendA")
```

Bị từ chối → `RequestNotPermitted` → **429** `RATE_LIMIT_ERROR`.
Các thuật toán phổ biến: Fixed window, Sliding window, Token bucket, Leaky bucket. Ở quy mô nhiều instance nên rate limit tập trung (Nginx `limit_req`, API Gateway, Redis).

## 3. Virtual Threads (Java 21+)

`spring.threads.virtual.enabled: true` → Tomcat xử lý mỗi request trên một **virtual thread**.

- Platform thread = thread OS (~1MB stack), pool 200 → tối đa 200 request blocking song song.
- Virtual thread do JVM lập lịch, rất rẻ (vài KB) → hàng trăm nghìn request blocking I/O song song.
- Thử: `GET /ticket/ping/java` ngủ 1s. Với 200 platform thread ≈ 200 req/s; với virtual thread tăng theo số client.
- Lưu ý: virtual thread không làm CPU nhanh hơn, và nút thắt chuyển sang **connection pool** (Hikari 20, Redis pool) → phải chỉnh các pool này cho phù hợp.
