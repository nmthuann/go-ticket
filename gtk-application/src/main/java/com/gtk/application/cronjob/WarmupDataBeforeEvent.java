package com.gtk.application.cronjob;

import com.gtk.application.service.order.cache.StockOrderCacheService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Warm-up dữ liệu trước giờ mở bán: đẩy tồn kho từ MySQL lên Redis
 * để request đầu tiên không phải xuyên xuống DB.
 * <p>
 * Bật bằng {@code gtk.warmup.enabled=true} và danh sách {@code gtk.warmup.ticket-ids}.
 */
@Component
@Slf4j
public class WarmupDataBeforeEvent {

    @Autowired
    private StockOrderCacheService stockOrderCacheService;

    @Value("${gtk.warmup.enabled:false}")
    private boolean enabled;

    @Value("${gtk.warmup.ticket-ids:}")
    private List<Long> ticketIds;

    /** Chạy 1 lần khi ứng dụng đã sẵn sàng. */
    @EventListener(ApplicationReadyEvent.class)
    public void loadDataTicketItemOnce() {
        warmup("startup");
    }

    /** Chạy định kỳ (mặc định mỗi 5 phút) để đồng bộ lại tồn kho nếu cần. */
    @Scheduled(cron = "${gtk.warmup.cron:0 */5 * * * *}")
    public void loadDataTicketItemPeriodically() {
        warmup("cron");
    }

    private void warmup(String trigger) {
        if (!enabled || ticketIds == null || ticketIds.isEmpty()) {
            return;
        }
        for (Long ticketId : ticketIds) {
            try {
                boolean ok = stockOrderCacheService.addStockAvailableToCache(ticketId);
                log.info("Warm-up [{}] ticketId={} -> {}", trigger, ticketId, ok);
            } catch (RuntimeException e) {
                log.error("Warm-up [{}] ticketId={} failed: {}", trigger, ticketId, e.getMessage());
            }
        }
    }
}
