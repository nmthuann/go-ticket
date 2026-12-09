package com.gtk.application.service.ticket.cache;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.gtk.domain.model.entity.TicketDetail;
import com.gtk.domain.service.TicketDetailDomainService;
import com.gtk.infrastructure.cache.redis.RedisInfraService;
import com.gtk.infrastructure.distributed.redisson.RedisDistributedLocker;
import com.gtk.infrastructure.distributed.redisson.RedisDistributedService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * Các bước tiến hoá của chiến lược cache (giữ lại để so sánh khi benchmark):
 * <ol>
 *     <li>{@link #getTicketDefaultCacheNormal} - Cache-aside cơ bản (Redis).</li>
 *     <li>{@link #getTicketDefaultCacheVip}    - + Distributed Lock chống Cache Breakdown (hot key hết hạn).</li>
 *     <li>{@link #getTicketDefaultCacheLocal}  - + Local cache (Guava) làm L1 trước Redis.</li>
 * </ol>
 * Bản hoàn chỉnh có version: {@link TicketDetailCacheServiceRefactor}.
 */
@Service
@Slf4j
public class TicketDetailCacheService {

    @Autowired
    private RedisDistributedService redisDistributedService;
    @Autowired
    private RedisInfraService redisInfraService;
    @Autowired
    private TicketDetailDomainService ticketDetailDomainService;

    private static final Cache<Long, TicketDetail> ticketDetailLocalCache = CacheBuilder.newBuilder()
            .initialCapacity(10)
            .concurrencyLevel(2)
            .expireAfterAccess(5, TimeUnit.MINUTES)
            .build();

    /**
     * V1 - Cache-aside: Redis -> miss -> DB -> set Redis.
     * Vấn đề: khi key hot hết hạn, hàng nghìn request cùng lúc xuyên xuống DB (Cache Breakdown);
     * id không tồn tại thì lần nào cũng hỏi DB (Cache Penetration).
     */
    public TicketDetail getTicketDefaultCacheNormal(Long id, Long version) {
        TicketDetail ticketDetail = redisInfraService.getObject(genEventItemKey(id), TicketDetail.class);
        if (ticketDetail != null) {
            return ticketDetail;
        }
        ticketDetail = ticketDetailDomainService.getTicketDetailById(id);
        if (ticketDetail != null) {
            redisInfraService.setObject(genEventItemKey(id), ticketDetail);
        }
        return ticketDetail;
    }

    /**
     * V2 - Redis + Distributed Lock (Redisson): chỉ 1 request được xuống DB, các request khác chờ/thử lại.
     * Double-check cache sau khi lấy được lock.
     */
    public TicketDetail getTicketDefaultCacheVip(Long id, Long version) {
        TicketDetail ticketDetail = redisInfraService.getObject(genEventItemKey(id), TicketDetail.class);
        if (ticketDetail != null) {
            return ticketDetail;
        }
        return loadFromDatabaseWithLock(id, version);
    }

    /**
     * V3 - Local cache (L1, trong JVM) -> Redis (L2) -> Lock -> DB.
     */
    public TicketDetail getTicketDefaultCacheLocal(Long id, Long version) {
        // 1. Local cache
        TicketDetail ticketDetail = ticketDetailLocalCache.getIfPresent(id);
        if (ticketDetail != null) {
            return ticketDetail;
        }
        // 2. Distributed cache
        ticketDetail = redisInfraService.getObject(genEventItemKey(id), TicketDetail.class);
        if (ticketDetail != null) {
            ticketDetailLocalCache.put(id, ticketDetail);
            return ticketDetail;
        }
        // 3. Lock + DB
        ticketDetail = loadFromDatabaseWithLock(id, version);
        if (ticketDetail != null) { // Guava không cho phép value null
            ticketDetailLocalCache.put(id, ticketDetail);
        }
        return ticketDetail;
    }

    private TicketDetail loadFromDatabaseWithLock(Long id, Long version) {
        RedisDistributedLocker locker = redisDistributedService.getDistributedLock(genEventItemKeyLock(id));
        try {
            // chờ tối đa 1s để lấy lock, lock tự nhả sau 5s (phòng khi instance chết)
            boolean isLock = locker.tryLock(1, 5, TimeUnit.SECONDS);
            if (!isLock) {
                log.info("LOCK WAIT ITEM PLEASE... id={}, version={}", id, version);
                return null;
            }
            // Double-check: có thể request khác vừa nạp cache xong
            TicketDetail ticketDetail = redisInfraService.getObject(genEventItemKey(id), TicketDetail.class);
            if (ticketDetail != null) {
                return ticketDetail;
            }
            ticketDetail = ticketDetailDomainService.getTicketDetailById(id);
            if (ticketDetail == null) {
                log.info("TICKET NOT EXISTS id={}", id);
                return null;
            }
            redisInfraService.setObject(genEventItemKey(id), ticketDetail);
            return ticketDetail;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for lock", e);
        } finally {
            // Thành công hay thất bại cũng PHẢI unlock (unlock() chỉ nhả nếu thread hiện tại đang giữ)
            locker.unlock();
        }
    }

    // Khác prefix với TicketDetailCacheServiceRefactor vì value ở đây là TicketDetail "trần" (không có version)
    private String genEventItemKey(Long itemId) {
        return "PRO_TICKET:ITEM_RAW:" + itemId;
    }

    private String genEventItemKeyLock(Long itemId) {
        return "PRO_LOCK_KEY_ITEM" + itemId;
    }
}
