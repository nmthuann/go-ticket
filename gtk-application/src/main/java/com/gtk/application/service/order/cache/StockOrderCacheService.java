package com.gtk.application.service.order.cache;

import com.gtk.domain.model.entity.TicketDetail;
import com.gtk.domain.service.TicketDetailDomainService;
import com.gtk.infrastructure.cache.redis.RedisInfraService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Tồn kho trên Redis - "tuyến phòng thủ" trước MySQL khi flash sale.
 */
@Service
@Slf4j
public class StockOrderCacheService {

    /** Kết quả của Lua script. */
    public static final int STOCK_OK = 1;
    public static final int STOCK_NOT_ENOUGH = 0;
    public static final int STOCK_NOT_WARMED_UP = -1;

    /**
     * Đọc - so sánh - ghi trong 1 lần chạy nguyên tử trên Redis (Redis đơn luồng thực thi script).
     * -1: chưa warm-up (key không tồn tại), 0: không đủ hàng, 1: đã trừ.
     */
    private static final String LUA_DECREASE_STOCK =
            "local stock = tonumber(redis.call('GET', KEYS[1])); " +
            "if (stock == nil) then return -1; end; " +
            "local quantity = tonumber(ARGV[1]); " +
            "if (stock >= quantity) then " +
            "    redis.call('DECRBY', KEYS[1], quantity); " +
            "    return 1; " +
            "end; " +
            "return 0;";

    @Autowired
    private RedisInfraService redisInfraService;
    @Autowired
    private TicketDetailDomainService ticketDetailDomainService;

    /** Warm-up: nạp stock_available từ MySQL lên Redis trước giờ mở bán. */
    public boolean addStockAvailableToCache(Long ticketId) {
        if (ticketId == null) {
            return false;
        }
        // Đọc thẳng DB (nguồn sự thật), KHÔNG đọc qua local cache 5 phút:
        // giá trị cũ ghi đè lên Redis sẽ làm bán vượt số vé thật.
        TicketDetail ticketDetail = ticketDetailDomainService.getTicketDetailById(ticketId);
        if (ticketDetail == null) {
            return false;
        }
        int stockAvailable = ticketDetail.getStockAvailable();
        String key = getKeyStockItemCache(ticketId);
        redisInfraService.setInt(key, stockAvailable);
        log.info("Warm-up stock cache ticketId={}, key={}, stock={}", ticketId, key, stockAvailable);
        return true;
    }

    public Integer getStockCache(Long ticketId) {
        return redisInfraService.getInt(getKeyStockItemCache(ticketId));
    }

    /**
     * KHÔNG an toàn - chỉ để demo race condition: GET rồi SET là 2 lệnh riêng,
     * 2 request cùng đọc 100 sẽ cùng ghi 99 -> bán vượt (oversell).
     */
    public int decreaseStockCache(Long ticketId, Integer quantity) {
        String key = getKeyStockItemCache(ticketId);
        Integer stockAvailable = redisInfraService.getInt(key);
        if (stockAvailable == null) {
            return STOCK_NOT_WARMED_UP;
        }
        if (stockAvailable >= quantity) {
            redisInfraService.setInt(key, stockAvailable - quantity);
            return STOCK_OK;
        }
        return STOCK_NOT_ENOUGH;
    }

    /** An toàn - trừ tồn kho bằng Lua script (atomic). */
    public int decreaseStockCacheByLUA(Long ticketId, Integer quantity) {
        Long result = redisInfraService.executeScript(
                LUA_DECREASE_STOCK, Long.class, List.of(getKeyStockItemCache(ticketId)), quantity);
        int code = result == null ? STOCK_NOT_WARMED_UP : result.intValue();
        log.debug("Lua decrease stock ticketId={}, quantity={}, result={}", ticketId, quantity, code);
        return code;
    }

    /** Bù trừ (compensation) khi đã trừ trên Redis nhưng ghi DB thất bại. */
    public void rollbackStockCache(Long ticketId, Integer quantity) {
        redisInfraService.executeScript(
                "if redis.call('EXISTS', KEYS[1]) == 1 then return redis.call('INCRBY', KEYS[1], ARGV[1]) end; return 0;",
                Long.class, List.of(getKeyStockItemCache(ticketId)), quantity);
    }

    private String getKeyStockItemCache(Long ticketId) {
        return "PRO_TICKET:STOCK:" + ticketId;
    }
}
