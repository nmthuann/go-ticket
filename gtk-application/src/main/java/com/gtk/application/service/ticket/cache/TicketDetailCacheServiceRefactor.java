package com.gtk.application.service.ticket.cache;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.gtk.application.model.cache.TicketDetailCache;
import com.gtk.domain.model.entity.TicketDetail;
import com.gtk.domain.service.TicketDetailDomainService;
import com.gtk.infrastructure.cache.redis.RedisInfraService;
import com.gtk.infrastructure.distributed.redisson.RedisDistributedLocker;
import com.gtk.infrastructure.distributed.redisson.RedisDistributedService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Multi-level cache có version:
 * <pre>
 *   Local cache (Guava, L1)  ->  Redis (L2)  ->  Distributed Lock  ->  MySQL
 * </pre>
 * Client gửi kèm {@code version} đang giữ:
 * <ul>
 *     <li>version == null / <= version local  -> trả luôn từ L1.</li>
 *     <li>version > version local             -> L1 đã cũ, đọc lại từ L2 rồi cập nhật L1.</li>
 * </ul>
 */
@Service
@Slf4j
public class TicketDetailCacheServiceRefactor {

    /** null-object được cache ngắn hạn để chống Cache Penetration mà không giữ "không tồn tại" quá lâu. */
    private static final Duration NOT_FOUND_TTL = Duration.ofSeconds(60);

    @Autowired
    private RedisDistributedService redisDistributedService;
    @Autowired
    private RedisInfraService redisInfraService;
    @Autowired
    private TicketDetailDomainService ticketDetailDomainService;

    private static final Cache<Long, TicketDetailCache> ticketDetailLocalCache = CacheBuilder.newBuilder()
            .initialCapacity(10)
            .concurrencyLevel(2)
            .expireAfterWrite(5, TimeUnit.MINUTES)
            .build();

    /** Có đơn hàng -> dữ liệu (tồn kho) đã đổi -> xoá L1 + L2. */
    public boolean orderTicketByUser(Long ticketId) {
        ticketDetailLocalCache.invalidate(ticketId);
        redisInfraService.delete(genEventItemKey(ticketId));
        return true;
    }

    public TicketDetailCache getTicketDetail(Long ticketId, Long version) {
        TicketDetailCache local = getTicketDetailLocalCache(ticketId);
        if (local != null) {
            if (version == null || local.getVersion() == null || version <= local.getVersion()) {
                log.debug("GET TICKET FROM LOCAL CACHE: versionUser={}, versionLocal={}", version, local.getVersion());
                return local;
            }
            // version client > version local -> L1 cũ
        }
        return getTicketDetailDistributedCache(ticketId);
    }

    /** Đọc từ Redis, miss thì xuống DB (có lock), rồi nạp lại L1. */
    public TicketDetailCache getTicketDetailDistributedCache(Long ticketId) {
        TicketDetailCache cache = redisInfraService.getObject(genEventItemKey(ticketId), TicketDetailCache.class);
        if (cache == null) {
            log.debug("MISS DISTRIBUTED CACHE -> DATABASE, ticketId={}", ticketId);
            cache = getTicketDetailDatabase(ticketId);
        }
        if (cache != null) { // Guava không nhận value null (null = không lấy được lock)
            ticketDetailLocalCache.put(ticketId, cache);
        }
        return cache;
    }

    /** Chỉ 1 request/instance được xuống DB cho 1 ticketId tại 1 thời điểm. */
    public TicketDetailCache getTicketDetailDatabase(Long ticketId) {
        RedisDistributedLocker locker = redisDistributedService.getDistributedLock(genEventItemKeyLock(ticketId));
        try {
            boolean isLock = locker.tryLock(1, 5, TimeUnit.SECONDS);
            if (!isLock) {
                return null; // client retry
            }
            // Double-check sau khi có lock
            TicketDetailCache cache = redisInfraService.getObject(genEventItemKey(ticketId), TicketDetailCache.class);
            if (cache != null) {
                return cache;
            }
            TicketDetail ticketDetail = ticketDetailDomainService.getTicketDetailById(ticketId);
            cache = new TicketDetailCache().withClone(ticketDetail).withVersion(System.currentTimeMillis());
            if (ticketDetail == null) {
                redisInfraService.setObject(genEventItemKey(ticketId), cache, NOT_FOUND_TTL);
            } else {
                redisInfraService.setObject(genEventItemKey(ticketId), cache);
            }
            return cache;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for lock", e);
        } finally {
            locker.unlock();
        }
    }

    public TicketDetailCache getTicketDetailLocalCache(Long ticketId) {
        return ticketDetailLocalCache.getIfPresent(ticketId);
    }

    private String genEventItemKey(Long ticketId) {
        return "PRO_TICKET:ITEM:" + ticketId;
    }

    private String genEventItemKeyLock(Long ticketId) {
        return "PRO_LOCK_KEY_ITEM" + ticketId;
    }
}
