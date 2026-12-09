# 04 – Giám sát: Prometheus, Grafana, Exporters, ELK

## 1. Mô hình Pull của Prometheus

```text
Prometheus ──(HTTP GET mỗi 5s)──► /actuator/prometheus   (go-ticket, Micrometer)
           ──────────────────────► :9100/metrics          (node-exporter: CPU, RAM, disk)
           ──────────────────────► :9104/metrics          (mysqld-exporter)
           ──────────────────────► :9121/metrics          (redis-exporter)
Grafana ──(PromQL)──► Prometheus ──► vẽ dashboard, cảnh báo
```

- Prometheus **chủ động kéo** (pull) metrics theo `scrape_interval`, lưu dạng time-series.
- Ứng dụng chỉ cần **expose** endpoint: `spring-boot-starter-actuator` + `micrometer-registry-prometheus`.
- Cấu hình scrape: `environment/prometheus/prometheus.yml` (dùng `host.docker.internal` vì app chạy trên host).

## 2. 4 loại metric

| Loại | Ý nghĩa | Ví dụ |
|---|---|---|
| Counter | Chỉ tăng | `http_server_requests_seconds_count` |
| Gauge | Lên xuống | `jvm_memory_used_bytes`, `hikaricp_connections_active` |
| Histogram | Phân phối theo bucket | latency → tính p95, p99 |
| Summary | Quantile tính phía client | |

## 3. PromQL hay dùng

```promql
# Throughput (req/s) theo endpoint
sum by (uri) (rate(http_server_requests_seconds_count{application="go-ticket"}[1m]))

# Latency trung bình
sum(rate(http_server_requests_seconds_sum[1m])) / sum(rate(http_server_requests_seconds_count[1m]))

# Tỉ lệ lỗi 5xx
sum(rate(http_server_requests_seconds_count{status=~"5.."}[1m])) / sum(rate(http_server_requests_seconds_count[1m]))

# Connection pool DB đang dùng
hikaricp_connections_active

# MySQL QPS
rate(mysql_global_status_queries[1m])

# Redis hit ratio
rate(redis_keyspace_hits_total[1m]) / (rate(redis_keyspace_hits_total[1m]) + rate(redis_keyspace_misses_total[1m]))
```

## 4. Grafana

1. http://localhost:3000 (admin/admin) → *Connections → Data sources → Prometheus* → URL `http://prometheus:9090`.
2. *Dashboards → Import* các ID: **4701** (JVM Micrometer), **1860** (Node Exporter Full), **7362** (MySQL Overview), **763** (Redis).
3. Dữ liệu Grafana lưu ở `environment/grafana-storage/` (không commit).

## 5. ELK – tập trung log

```text
go-ticket (logback + LogstashTcpSocketAppender, JSON) ──TCP :5044──► Logstash ──► Elasticsearch (index pre-ticket-YYYY.MM.dd) ──► Kibana
```

- Bật bằng profile: `--spring.profiles.active=elk` (xem `gtk-start/src/main/resources/logback-spring.xml`).
- Kibana: tạo *Data view* với pattern `pre-ticket-*`.
- Đổi địa chỉ Logstash: biến môi trường `LOGSTASH_DESTINATION=host:port`.

## 6. Ghi chú khi benchmark

- Tắt `spring.jpa.show-sql` – in SQL ra console làm nghẽn throughput.
- Theo dõi đồng thời: req/s, p99 latency, CPU app, `hikaricp_connections_pending`, MySQL row lock waits, Redis ops/s.
