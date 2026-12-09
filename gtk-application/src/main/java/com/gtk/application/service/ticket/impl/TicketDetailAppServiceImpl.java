package com.gtk.application.service.ticket.impl;

import com.gtk.application.mapper.TicketDetailMapper;
import com.gtk.application.model.TicketDetailDTO;
import com.gtk.application.model.cache.TicketDetailCache;
import com.gtk.application.service.ticket.TicketDetailAppService;
import com.gtk.application.service.ticket.cache.TicketDetailCacheServiceRefactor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class TicketDetailAppServiceImpl implements TicketDetailAppService {

    /*
     * Các phiên bản cache để so sánh khi benchmark (xem TicketDetailCacheService):
     *  - getTicketDefaultCacheNormal : Redis, chưa chống Cache Breakdown
     *  - getTicketDefaultCacheVip    : Redis + Distributed Lock (Redisson)
     *  - getTicketDefaultCacheLocal  : Guava (L1) + Redis (L2) + Distributed Lock
     * Bản đang dùng: TicketDetailCacheServiceRefactor (L1 + L2 + Lock + version).
     */
    @Autowired
    private TicketDetailCacheServiceRefactor ticketDetailCacheServiceRefactor;

    @Override
    public TicketDetailDTO getTicketDetailById(Long ticketId, Long version) {
        log.debug("getTicketDetailById ticketId={}, version={}", ticketId, version);
        TicketDetailCache cache = ticketDetailCacheServiceRefactor.getTicketDetail(ticketId, version);
        if (cache == null || cache.getTicketDetail() == null) {
            return null;
        }
        TicketDetailDTO dto = TicketDetailMapper.mapperToTicketDetailDTO(cache.getTicketDetail());
        dto.setVersion(cache.getVersion());
        return dto;
    }

    @Override
    public boolean orderTicketByUser(Long ticketId) {
        return ticketDetailCacheServiceRefactor.orderTicketByUser(ticketId);
    }
}
