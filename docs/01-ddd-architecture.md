# 01 – Kiến trúc DDD trong go-ticket

## 1. DDD là gì?

**Domain-Driven Design** (Eric Evans, 2003) là cách thiết kế phần mềm lấy **nghiệp vụ (domain)** làm trung tâm:
code phản ánh đúng ngôn ngữ và quy tắc của người làm nghiệp vụ, còn công nghệ (DB, cache, HTTP) chỉ là chi tiết có thể thay.

Hai nửa của DDD:

| Strategic Design (chiến lược) | Tactical Design (chiến thuật) |
|---|---|
| **Bounded Context** – ranh giới mà trong đó một thuật ngữ có nghĩa duy nhất (vd: *Ticket*, *Order*, *Event*) | **Entity** – có định danh, vòng đời (vd: `TicketDetail` có `id`) |
| **Ubiquitous Language** – dev & nghiệp vụ dùng chung từ ngữ | **Value Object** – không có định danh, so sánh bằng giá trị (vd: `Money`, `Quantity`) |
| **Context Map** – quan hệ giữa các context | **Aggregate / Aggregate Root** – cụm đối tượng thay đổi cùng nhau, chỉ truy cập qua root |
| | **Domain Service** – nghiệp vụ không thuộc riêng entity nào |
| | **Repository** – "bộ sưu tập" aggregate, che giấu cách lưu trữ |
| | **Domain Event** – điều đã xảy ra trong domain (vd: `TicketOrdered`) |

## 2. Kiến trúc phân tầng

```text
┌──────────────────────────────────────────┐
│ Interface (gtk-controller)               │  REST, validate input, format output
├──────────────────────────────────────────┤
│ Application (gtk-application)            │  Use case, transaction, cache, DTO
├──────────────────────────────────────────┤
│ Domain (gtk-domain)                      │  Entity, Domain Service, Repository (interface)
├──────────────────────────────────────────┤
│ Infrastructure (gtk-infrastructure)      │  JPA, Redis, Redisson, MQ... (hiện thực interface)
└──────────────────────────────────────────┘
```

Quy tắc vàng: **mũi tên phụ thuộc hướng vào Domain**. Domain không import Spring Data JPA Repository, Redis hay HTTP.

## 3. Port & Adapter (Hexagonal) trong code

```mermaid
classDiagram
    direction LR
    class TicketOrderRepository {
        <<interface / Port – gtk-domain>>
        +decreaseStockLevel1(id, q) bool
        +decreaseStockLevel2(id, q) bool
        +decreaseStockLevel3CAS(id, old, q) bool
        +getStockAvailable(id) int
    }
    class TicketOrderRepositoryImpl {
        <<Adapter – gtk-infrastructure>>
    }
    class TicketOrderJpaMapper {
        <<Spring Data JPA>>
    }
    class TicketOrderDomainServiceImpl {
        <<Domain Service>>
        validateQuantity()
    }
    TicketOrderDomainServiceImpl --> TicketOrderRepository
    TicketOrderRepositoryImpl ..|> TicketOrderRepository
    TicketOrderRepositoryImpl --> TicketOrderJpaMapper
```

- `gtk-domain/.../repository/TicketOrderRepository.java` – **Port**: Domain nói "tôi cần trừ tồn kho".
- `gtk-infrastructure/.../repository/TicketOrderRepositoryImpl.java` – **Adapter**: làm bằng SQL qua JPA.
- Spring inject Adapter vào Domain Service lúc runtime (**Dependency Inversion**).

## 4. Vai trò từng tầng – ví dụ "đặt vé"

| Tầng | Lớp | Làm gì |
|---|---|---|
| Controller | `TicketOrderController#order` | Parse `ticketId`, `quantity`, `level`; trả `ResultMessage` |
| Application | `TicketOrderAppServiceImpl` | Chọn chiến lược, gọi Redis Lua, retry CAS, bù trừ khi DB lỗi |
| Domain | `TicketOrderDomainServiceImpl` | Business rule: `quantity > 0`, `old >= quantity` |
| Infrastructure | `TicketOrderJpaMapper` | Câu SQL `UPDATE ... WHERE stock >= :q` |

## 5. DTO vs Entity

- Entity (`TicketDetail`) gắn JPA, có thể có field nhạy cảm/không cần thiết.
- DTO (`TicketDetailDTO`) là "hợp đồng" với client, thêm `version` cho cache.
- Mapper (`TicketDetailMapper`) nằm ở Application → Controller không bao giờ thấy Entity.

## 6. Hạn chế hiện tại & hướng cải thiện

- Entity đang là **anemic model** (chỉ getter/setter + JPA annotation). Bước tiếp theo: đưa hành vi vào entity,
  ví dụ `ticketDetail.decreaseStock(quantity)` tự kiểm tra bất biến.
- Domain đang phụ thuộc `jakarta.persistence` (annotation). Thuần DDD sẽ tách **domain model** và **persistence model** + mapper.
- Chưa có Domain Event (`TicketOrderedEvent`) – sẽ dùng khi đưa Kafka vào (xem [05-kafka.md](05-kafka.md)).
