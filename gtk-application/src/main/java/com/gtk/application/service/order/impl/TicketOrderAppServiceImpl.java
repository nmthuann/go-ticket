package com.gtk.application.service.order.impl;

import com.gtk.application.service.order.TicketOrderAppService;
import com.gtk.application.service.order.cache.StockOrderCacheService;
import com.gtk.domain.service.TicketOrderDomainService;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class TicketOrderAppServiceImpl implements TicketOrderAppService {

    /** Số lần thử lại tối đa khi CAS thất bại do có người khác vừa cập nhật. */
    private static final int CAS_MAX_RETRY = 3;

    @Autowired
    private TicketOrderDomainService ticketOrderDomainService;
    @Autowired
    private StockOrderCacheService stockOrderCacheService;

    @Override
    public boolean decreaseStockLevel1(long ticketId, int quantity) {
        try {
            return ticketOrderDomainService.decreaseStockLevel1(ticketId, quantity);
        } catch (DataAccessException e) {
            log.error("Level1 failed ticketId={}", ticketId, e);
            return false;
        }
    }

    @Override
    public boolean decreaseStockLevel2(long ticketId, int quantity) {
        try {
            return ticketOrderDomainService.decreaseStockLevel2(ticketId, quantity);
        } catch (PessimisticLockException | LockTimeoutException e) {
            log.warn("Level2 lock failed ticketId={}: {}", ticketId, e.getMessage());
            return false;
        } catch (DataAccessException e) {
            log.error("Level2 failed ticketId={}", ticketId, e);
            return false;
        }
    }

    @Override
    public boolean decreaseStockLevel3CAS(long ticketId, int quantity) {
        try {
            for (int attempt = 1; attempt <= CAS_MAX_RETRY; attempt++) {
                int oldStockAvailable = ticketOrderDomainService.getStockAvailable(ticketId);
                if (oldStockAvailable < quantity) {
                    return false; // hết hàng -> không cần retry
                }
                if (ticketOrderDomainService.decreaseStockLevel3CAS(ticketId, oldStockAvailable, quantity)) {
                    return true;
                }
                log.debug("CAS conflict ticketId={}, attempt={}", ticketId, attempt);
            }
            return false;
        } catch (DataAccessException e) {
            log.error("Level3 CAS failed ticketId={}", ticketId, e);
            return false;
        }
    }

    @Override
    public boolean decreaseStockLevel4Lua(long ticketId, int quantity) {
        int cacheResult = stockOrderCacheService.decreaseStockCacheByLUA(ticketId, quantity);
        if (cacheResult == StockOrderCacheService.STOCK_NOT_WARMED_UP) {
            log.warn("Stock cache not warmed up ticketId={} -> fallback DB level1", ticketId);
            return decreaseStockLevel1(ticketId, quantity);
        }
        if (cacheResult != StockOrderCacheService.STOCK_OK) {
            return false; // Redis đã chặn -> không chạm DB
        }
        boolean dbOk = decreaseStockLevel1(ticketId, quantity);
        if (!dbOk) {
            // Redis đã trừ nhưng DB không trừ được -> trả lại hàng cho Redis
            stockOrderCacheService.rollbackStockCache(ticketId, quantity);
        }
        return dbOk;
    }

    @Override
    public int getStockAvailable(long ticketId) {
        return ticketOrderDomainService.getStockAvailable(ticketId);
    }

    @Override
    public boolean warmupStockCache(long ticketId) {
        return stockOrderCacheService.addStockAvailableToCache(ticketId);
    }
}
