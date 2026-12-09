# 05 – Kafka & đặt vé bất đồng bộ

> Trạng thái: **hạ tầng đã sẵn sàng** (`environment/docker-compose-broker-kafka.yml`), code tích hợp nằm trong roadmap.

## 1. Khái niệm cốt lõi

| Khái niệm | Giải thích |
|---|---|
| **Broker** | Một server Kafka. Cluster = nhiều broker |
| **Topic** | Kênh chứa message theo chủ đề, vd `ticket.order.created` |
| **Partition** | Topic chia thành nhiều phần để song song hoá; **thứ tự chỉ đảm bảo trong 1 partition** |
| **Offset** | Vị trí message trong partition; consumer tự quản lý đã đọc tới đâu |
| **Producer** | Gửi message; chọn partition theo key (cùng key → cùng partition) |
| **Consumer Group** | Nhóm consumer chia nhau partition; mỗi partition chỉ 1 consumer trong group đọc |
| **Replication** | Bản sao partition trên nhiều broker để chịu lỗi |
| **KRaft** | Kafka ≥ 3.3 tự quản metadata bằng Raft, **không cần Zookeeper** (Kafka 4 bỏ hẳn Zookeeper) |

Chạy local: `docker compose -f environment/docker-compose-broker-kafka.yml up -d` → Kafka UI http://localhost:8080, bootstrap từ host `localhost:9193`.

## 2. Vì sao cần Kafka cho flash sale?

Hiện tại (Level 4): Redis giữ chỗ → **ghi DB đồng bộ** trong request. DB vẫn là nút cổ chai ở đỉnh tải, và nếu DB lỗi thì phải bù trừ ngay.

Thiết kế bất đồng bộ:

```mermaid
sequenceDiagram
    participant C as Client
    participant API as go-ticket API
    participant R as Redis (Lua)
    participant K as Kafka topic ticket.order.created
    participant W as Order Consumer
    participant DB as MySQL

    C->>API: POST /order
    API->>R: Lua giữ chỗ (atomic)
    alt hết hàng
        API-->>C: 409 hết vé
    else giữ chỗ OK
        API->>K: send(key=ticketId, {orderId, userId, qty})
        API-->>C: 202 Accepted (orderId, trạng thái PENDING)
        K->>W: poll
        W->>DB: INSERT ticket_order + UPDATE stock (idempotent theo orderId)
        W-->>K: commit offset
    end
```

Lợi ích:
- **Peak shaving** (gọt đỉnh): API trả lời trong vài ms, DB xử lý theo tốc độ của nó.
- **Bền vững**: message nằm trên Kafka, consumer chết thì instance khác đọc tiếp.
- **Tách rời**: thêm consumer gửi email/thông báo mà không sửa luồng đặt vé.

Cần lưu ý:
- **Idempotency**: Kafka đảm bảo *at-least-once* → consumer có thể nhận trùng → dùng `orderId` làm unique key.
- **Thứ tự**: dùng `ticketId` làm message key để các đơn cùng vé vào cùng partition.
- **Dead Letter Topic** cho message lỗi nhiều lần.
- Client cần API tra trạng thái đơn (`PENDING → CONFIRMED/FAILED`).

## 3. Kế hoạch tích hợp (gợi ý)

1. Thêm `spring-kafka` vào `gtk-infrastructure`, cấu hình `spring.kafka.bootstrap-servers=localhost:9193`.
2. Domain: định nghĩa `TicketOrderedEvent` + port `OrderEventPublisher`.
3. Infrastructure: `KafkaOrderEventPublisher` (adapter).
4. Application: Level 5 = Lua + publish event; consumer `@KafkaListener` ghi DB.
5. Bảng `ticket_order(id, order_id UNIQUE, ticket_id, user_id, quantity, status, created_at)`.
