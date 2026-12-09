# go-ticket 🎫

> Hệ thống **bán vé sự kiện / flash sale** chịu tải cao, xây dựng theo **Domain-Driven Design (DDD)** với Spring Boot 4 + Java 25.
> Mục tiêu: đi từ vài trăm lên **hàng chục nghìn request/giây** mà **không bán vượt số vé** (oversell).

![Java](https://img.shields.io/badge/Java-25-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F)
![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1)
![Redis](https://img.shields.io/badge/Redis-Redisson-DC382D)
![Prometheus](https://img.shields.io/badge/Monitoring-Prometheus%20%2B%20Grafana-E6522C)

---

## Mục lục

1. [Description – Mô tả](#1-description--mô-tả)
2. [Architecture – Kiến trúc](#2-architecture--kiến-trúc)
3. [Luồng hoạt động](#3-luồng-hoạt-động)
4. [Công nghệ sử dụng](#4-công-nghệ-sử-dụng)
5. [Cấu trúc thư mục](#5-cấu-trúc-thư-mục)
6. [Chạy dự án](#6-chạy-dự-án)
7. [API](#7-api)
8. [Giám sát & Benchmark](#8-giám-sát--benchmark)
9. [Tài liệu chuyên sâu (docs/)](#9-tài-liệu-chuyên-sâu-docs)
10. [Roadmap](#10-roadmap)

---

## 1. Description – Mô tả

Bài toán: một sự kiện mở bán 1.000 vé lúc 12:00. Đúng 12:00 có hàng chục nghìn người cùng bấm "Xem vé" và "Đặt vé".
Hệ thống phải:

| Yêu cầu | Cách giải quyết trong go-ticket |
|---|---|
| **Đọc nhanh** thông tin vé dưới tải lớn | Cache 2 tầng: **Local cache (Guava)** → **Redis** → MySQL |
| **Không sập DB** khi cache hết hạn (Cache Breakdown) | **Distributed Lock (Redisson)** + double-check |
| **Không bị spam** id không tồn tại (Cache Penetration) | Cache cả kết quả "không tồn tại" với TTL ngắn |
| **Không bán vượt** số vé (race condition) | 4 chiến lược trừ tồn kho: Conditional UPDATE, Pessimistic Lock, **CAS**, **Redis Lua** |
| **Chịu lỗi** khi phụ thuộc chậm/chết | Resilience4j: Circuit Breaker, Rate Limiter |
| **Biết hệ thống đang ra sao** | Prometheus + Grafana + Exporters, ELK cho log |
| **Đo được** cải tiến | JMeter test plan trong `benchmark/plans` |

Đã kiểm chứng: bắn **700 request đặt vé đồng thời** (64 luồng) vào vé còn **496** chỗ bằng chiến lược Lua → tồn kho DB và Redis cùng về đúng **0**, không âm.

---

## 2. Architecture – Kiến trúc

### 2.1 DDD – 4 tầng, 5 module Maven

```mermaid
flowchart TB
    subgraph start["gtk-start (Bootstrap)"]
        S[StartApplication<br/>application.yml, logback]
    end
    subgraph controller["gtk-controller (Interface / Presentation)"]
        C[REST Controller<br/>ResultMessage, ExceptionHandler]
    end
    subgraph application["gtk-application (Application)"]
        A[AppService – điều phối use case<br/>DTO, Mapper, Cache service, Cronjob]
    end
    subgraph domain["gtk-domain (Domain – lõi nghiệp vụ)"]
        D[Entity, Domain Service<br/>Repository interface = Port]
    end
    subgraph infra["gtk-infrastructure (Infrastructure)"]
        I[JPA Repository impl = Adapter<br/>Redis, Redisson, Config]
    end

    S --> C --> A
    A --> D
    A --> I
    I -- implements --> D
```

| Module | Trách nhiệm | Phụ thuộc |
|---|---|---|
| `gtk-domain` | Entity (`Ticket`, `TicketDetail`), Domain Service, **interface** Repository. Không biết DB/Redis là gì. | chỉ JPA annotation |
| `gtk-infrastructure` | Hiện thực Repository bằng Spring Data JPA, Redis (`RedisInfraService`), khoá phân tán (`RedisDistributedService`). | domain |
| `gtk-application` | Use case: xem vé, đặt vé, warm-up. Ghép cache + domain, map Entity → DTO. | domain, infrastructure |
| `gtk-controller` | REST API, chuẩn hoá response, bắt exception. | application |
| `gtk-start` | `main()`, cấu hình, đóng gói fat-jar, Prometheus registry. | controller |

> Nguyên tắc **Dependency Inversion**: Domain định nghĩa `TicketOrderRepository` (Port), Infrastructure cung cấp `TicketOrderRepositoryImpl` (Adapter).
> Đổi MySQL sang PostgreSQL chỉ đụng tầng Infrastructure. Chi tiết: [docs/01-ddd-architecture.md](docs/01-ddd-architecture.md).

### 2.2 Kiến trúc triển khai

```mermaid
flowchart LR
    U[Client / JMeter] --> N[Nginx LB<br/>optional]
    N --> APP1[go-ticket :1122]
    U --> APP1
    APP1 -- L1 --> G[(Guava<br/>Local cache)]
    APP1 -- L2 / Lua / Lock --> R[(Redis :6319)]
    APP1 -- JPA --> M[(MySQL :3316)]
    APP1 -. /actuator/prometheus .-> P[Prometheus :9090]
    NE[node-exporter] -.-> P
    ME[mysqld-exporter] -.-> P
    RE[redis-exporter] -.-> P
    P --> GF[Grafana :3000]
    APP1 -. log JSON :5044 .-> LS[Logstash] --> ES[(Elasticsearch)] --> K[Kibana :5601]
    APP1 -. roadmap .-> KF[[Kafka :9193]]
```

---

## 3. Luồng hoạt động

### 3.1 Xem chi tiết vé – `GET /ticket/{id}/detail/{id}?version=`

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant API as TicketDetailController
    participant APP as TicketDetailCacheServiceRefactor
    participant L1 as Guava (Local)
    participant L2 as Redis
    participant LK as Redisson Lock
    participant DB as MySQL

    C->>API: GET detail (version?)
    API->>APP: getTicketDetail(id, version)
    APP->>L1: getIfPresent(id)
    alt L1 hit & version client <= version L1
        L1-->>APP: TicketDetailCache
    else L1 miss hoặc L1 cũ
        APP->>L2: GET PRO_TICKET:ITEM:{id}
        alt L2 hit
            L2-->>APP: cache
        else L2 miss
            APP->>LK: tryLock(wait 1s, lease 5s)
            APP->>L2: double-check
            APP->>DB: SELECT ticket_item
            APP->>L2: SET (null-object TTL 60s nếu không tồn tại)
            APP->>LK: unlock (finally)
        end
        APP->>L1: put(id, cache)
    end
    APP-->>API: DTO + version
    API-->>C: ResultMessage
```

### 3.2 Đặt vé – `POST /order/{id}?quantity=1&level=4`

```mermaid
flowchart TD
    A[Request đặt vé] --> B{Redis Lua<br/>GET → so sánh → DECRBY<br/>nguyên tử}
    B -- -1 chưa warm-up --> F[Fallback: UPDATE có điều kiện trên DB]
    B -- 0 hết hàng --> X[Trả về TICKET_STOCK_NOT_ENOUGH<br/>không chạm DB]
    B -- 1 giữ chỗ OK --> C[UPDATE ticket_item<br/>SET stock = stock - q<br/>WHERE id = ? AND stock >= q]
    C -- rows = 1 --> OK[Thành công]
    C -- rows = 0 / lỗi --> RB[INCRBY trả lại Redis<br/>compensation] --> X
```

So sánh 4 chiến lược (`level`):

| Level | Kỹ thuật | Ưu | Nhược |
|---|---|---|---|
| 1 | `UPDATE ... WHERE stock >= q` | Đơn giản, an toàn, 1 round-trip | Mọi request đều chạm DB, tranh chấp row lock |
| 2 | `SELECT ... FOR UPDATE` (Pessimistic) | Đọc–kiểm tra–ghi trong 1 transaction | Giữ lock lâu, throughput thấp nhất |
| 3 | **CAS** `WHERE stock = old` + retry | Không giữ lock khi đọc | Tải cao → nhiều xung đột, retry |
| 4 | **Redis Lua** chặn trước + Level 1 | Request thừa bị loại ngay tại Redis, DB chỉ nhận ~số vé | Cần warm-up, phải xử lý lệch Redis/DB |

Giải thích chi tiết: [docs/03-concurrency-stock.md](docs/03-concurrency-stock.md).

---

## 4. Công nghệ sử dụng

| Nhóm | Công nghệ | Vai trò |
|---|---|---|
| Ngôn ngữ / Framework | **Java 25**, **Spring Boot 4.1**, Spring Web MVC, Spring Data JPA | Nền tảng; **Virtual Threads** bật sẵn |
| Kiến trúc | **DDD**, Hexagonal (Port & Adapter), multi-module Maven | Tách nghiệp vụ khỏi hạ tầng |
| Database | **MySQL 8** + HikariCP | Nguồn sự thật (source of truth) |
| Cache | **Guava Cache** (L1), **Redis** (L2) | Giảm tải DB, tăng tốc đọc |
| Distributed Lock | **Redisson** | Chống Cache Breakdown |
| Atomic ops | **Redis Lua script** | Trừ tồn kho nguyên tử |
| Resilience | **Resilience4j** (Circuit Breaker, Rate Limiter) | Chịu lỗi, chống quá tải |
| Metrics | **Micrometer + Prometheus**, **Grafana**, node/mysqld/redis exporter | Giám sát |
| Logging | Logback + **Logstash encoder**, **ELK** (Elasticsearch, Logstash, Kibana) | Tập trung log |
| Messaging | **Apache Kafka 4 (KRaft)** + Kafka UI | Hạ tầng sẵn sàng cho đặt vé bất đồng bộ (roadmap) |
| Load balancing | **Nginx** | Chia tải nhiều instance |
| Benchmark | **Apache JMeter** | Đo throughput / latency |
| Container | Docker Compose | Dựng môi trường dev |

---

## 5. Cấu trúc thư mục

```text
go-ticket/
├── gtk-domain/            # Entity, Domain Service, Repository (Port)
├── gtk-infrastructure/    # JPA mapper/repository (Adapter), Redis, Redisson, config
├── gtk-application/       # AppService, cache service, DTO, mapper, cronjob warm-up
├── gtk-controller/        # REST controller, ResultMessage, GlobalExceptionHandler
├── gtk-start/             # main(), application.yml, logback-spring.xml
├── environment/           # Docker Compose + cấu hình hạ tầng (KHÔNG chứa data runtime)
│   ├── docker-compose-dev.yml          # bản lite: MySQL, Redis, Prometheus, Grafana
│   ├── docker-compose-full.yml         # + exporters + ELK
│   ├── docker-compose-broker-kafka.yml # Kafka KRaft + Kafka UI
│   ├── mysql/init/ticket_init.sql      # schema + dữ liệu mẫu
│   ├── prometheus/prometheus.yml
│   ├── mysql-exporter/.my.cnf
│   ├── elk/  nginx/
├── benchmark/
│   └── plans/go-ticket-load-test.jmx   # JMeter test plan (bản cài JMeter không commit)
└── docs/                  # Kiến thức: DDD, cache, CAS/lock, monitoring, Kafka...
```

---

## 6. Chạy dự án

### Yêu cầu
- **JDK 25**, Maven 3.9+
- Docker Desktop

### Bước 1 – Dựng hạ tầng

```bash
# bản lite (máy yếu): MySQL + Redis + Prometheus + Grafana
docker compose -f environment/docker-compose-dev.yml up -d

# hoặc bản đầy đủ: + node/mysqld/redis exporter + ELK
docker compose -f environment/docker-compose-full.yml up -d

# (tuỳ chọn) Kafka
docker compose -f environment/docker-compose-broker-kafka.yml up -d
```

Lần đầu MySQL tự chạy `environment/mysql/init/ticket_init.sql` → tạo DB `vetautet` với bảng `ticket`, `ticket_item` và 4 vé mẫu.
Dữ liệu container nằm ở `environment/data/` và `environment/grafana-storage/` (đã được `.gitignore`).

### Bước 2 – Build & chạy ứng dụng

```bash
mvn clean package -DskipTests
java -jar gtk-start/target/gtk-start-1.0-SNAPSHOT.jar
# hoặc
mvn -pl gtk-start -am spring-boot:run
```

Gửi log sang ELK: chạy với profile `elk` (`--spring.profiles.active=elk`).

### Cổng mặc định

| Dịch vụ | URL |
|---|---|
| go-ticket | http://localhost:1122 |
| Actuator / metrics | http://localhost:1122/actuator/prometheus |
| MySQL | `localhost:3316` (root / root1234 – **chỉ dev**) |
| Redis | `localhost:6319` |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 (admin / admin) |
| Kibana | http://localhost:5601 |
| Kafka UI | http://localhost:8080 |

---

## 7. API

| Method | Path | Mô tả |
|---|---|---|
| GET | `/ticket/{ticketId}/detail/{detailId}?version=` | Xem chi tiết vé (qua cache 2 tầng) |
| GET | `/ticket/{ticketId}/detail/{detailId}/order` | Xoá cache L1 + L2 của vé (mô phỏng sau khi có đơn) |
| GET | `/ticket/ping/java` | Ngủ 1s – so sánh Platform vs Virtual Thread |
| POST | `/order/{ticketId}?quantity=1&level=1..4` | Đặt vé với chiến lược trừ tồn kho tương ứng |
| GET | `/order/{ticketId}/stock` | Xem tồn kho trong DB |
| POST | `/order/{ticketId}/warmup` | Nạp tồn kho từ DB lên Redis (cần trước khi dùng level 4) |

Ví dụ:

```bash
curl http://localhost:1122/ticket/1/detail/1
curl -X POST http://localhost:1122/order/1/warmup
curl -X POST "http://localhost:1122/order/1?quantity=1&level=4"
```

Response thống nhất:

```json
{ "success": true, "code": 200, "message": "success", "timestamp": 1796807665866, "result": { "...": "..." } }
```

---

## 8. Giám sát & Benchmark

- **Prometheus** scrape `/actuator/prometheus` mỗi 5s (job `goticket-springboot`) cùng các exporter – xem `environment/prometheus/prometheus.yml`.
- **Grafana**: thêm datasource `http://prometheus:9090`, import dashboard gợi ý: *JVM Micrometer (4701)*, *Node Exporter Full (1860)*, *MySQL Overview (7362)*, *Redis (763)*.
- **JMeter**: tải JMeter về `benchmark/jemeter/` rồi chạy:

```bash
benchmark/jemeter/bin/jmeter -n -t benchmark/plans/go-ticket-load-test.jmx \
  -Jthreads=500 -JorderThreads=200 -Jduration=60 -JticketId=1 -Jlevel=4 \
  -l benchmark/results/run.jtl -e -o benchmark/results/report
```

Chi tiết: [docs/04-monitoring.md](docs/04-monitoring.md), [docs/07-benchmark.md](docs/07-benchmark.md).

---

## 9. Tài liệu chuyên sâu (docs/)

| File | Nội dung |
|---|---|
| [01-ddd-architecture.md](docs/01-ddd-architecture.md) | DDD là gì, Entity/Value Object/Aggregate, Port & Adapter, quy tắc phụ thuộc giữa module |
| [02-cache-strategy.md](docs/02-cache-strategy.md) | Cache-aside, Multi-level cache, Cache Breakdown/Penetration/Avalanche, Distributed Lock, versioning |
| [03-concurrency-stock.md](docs/03-concurrency-stock.md) | Race condition, Pessimistic vs Optimistic lock, **CAS**, ABA, Redis Lua, compensation |
| [04-monitoring.md](docs/04-monitoring.md) | Prometheus, Grafana, exporters, PromQL hay dùng, ELK |
| [05-kafka.md](docs/05-kafka.md) | Kafka KRaft, topic/partition/consumer group, thiết kế đặt vé bất đồng bộ |
| [06-resilience.md](docs/06-resilience.md) | Circuit Breaker, Rate Limiter, Virtual Threads |
| [07-benchmark.md](docs/07-benchmark.md) | Cách benchmark bằng JMeter, đọc kết quả |

---

## 10. Roadmap

- [x] Cấu trúc DDD multi-module
- [x] Cache 2 tầng + Distributed Lock + version
- [x] Trừ tồn kho: Conditional update, Pessimistic, CAS, Redis Lua
- [x] Prometheus/Grafana, ELK, JMeter plan
- [ ] Bảng `ticket_order` + idempotency key (chống đặt trùng)
- [ ] Đặt vé bất đồng bộ qua **Kafka** (Redis giữ chỗ → Kafka → consumer ghi DB)
- [ ] Áp `@RateLimiter` / `@CircuitBreaker` lên API thật
- [ ] Unit test / Integration test (Testcontainers)
- [ ] Dockerfile cho ứng dụng
