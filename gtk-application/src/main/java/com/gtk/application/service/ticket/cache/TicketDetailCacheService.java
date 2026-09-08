package com.gtk.application.service.ticket.cache;

import com.gtk.domain.model.entity.TicketDetail;
import com.gtk.domain.service.TicketDetailDomainService;
import com.gtk.infrastructure.cache.redis.RedisInfraService;
import com.gtk.infrastructure.distributed.redisson.RedisDistributedLocker;
import com.gtk.infrastructure.distributed.redisson.RedisDistributedService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class TicketDetailCacheService {

    @Autowired
    private RedisInfraService  redisInfraService;

    @Autowired
    private RedisDistributedService redisDistributedService;

    @Autowired
    private TicketDetailDomainService ticketDetailDomainService;

    public TicketDetail getTicketDefaultCacheNoVip(Long id, Long version) {
        log.info("Implement getTicketDefaultCacheNoVip, {}, {}", id, version);

        // STEP 1: GET CACHE
        TicketDetail ticketDetail = this.redisInfraService.getObject(genEventItemKey(id), TicketDetail.class);
        if (ticketDetail != null) {
            return ticketDetail;
        }

        // STEP 2: LOCK -> sử dụng Redisson (Distributed Lock)
        RedisDistributedLocker locker = redisDistributedService.getDistributedLock("PRO_LOCK_KEY_ITEM" + id);
        try {
            // 1. CREATE LOCK
            boolean isLock = locker.tryLock(1, 5, TimeUnit.SECONDS);
            // LƯU Ý: Cho dù thành công hay không vẫn phải unlock bằng mọi giá.
            if(!isLock){
                return ticketDetail;
            }
            // 2. GET CACHE
            ticketDetail = this.redisInfraService.getObject(genEventItemKey(id), TicketDetail.class);
            // 2.1 CACHE IS EXIST -> YES
            if (ticketDetail != null) {
                return ticketDetail;
            }
            // 2.2 IS EXIST -> NO -> READ Database
            ticketDetail = this.ticketDetailDomainService.getTicketDetailById(id);
            log.info("getTicketDefaultCacheNoVip : {}, {}:", ticketDetail, version) ;
            if (ticketDetail == null) {
                log.info("TICKET DETAIL NOT EXISTS");
                this.redisInfraService.setObject(genEventItemKey(id), ticketDetail);
                return ticketDetail;
            }
            redisInfraService.setObject(genEventItemKey(id), ticketDetail);
            return ticketDetail;
        }catch (Exception e){
            throw new RuntimeException(e);
        }finally {
            // LƯU Ý: Cho dù thành công hay không vẫn phải unlock bằng mọi giá.
            locker.unlock();
        }
    }


    private String genEventItemKey(Long itemId) {
        return "PRO_TICKET:ITEM:" + itemId;
    }
}
