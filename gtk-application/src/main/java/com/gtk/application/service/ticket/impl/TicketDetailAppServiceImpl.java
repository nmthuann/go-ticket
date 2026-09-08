package com.gtk.application.service.ticket.impl;

import com.gtk.application.service.ticket.TicketDetailAppService;
import com.gtk.application.service.ticket.cache.TicketDetailCacheService;
import com.gtk.domain.model.entity.TicketDetail;
import com.gtk.domain.service.TicketDetailDomainService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class TicketDetailAppServiceImpl implements TicketDetailAppService {

    @Autowired
    private TicketDetailDomainService  ticketDetailDomainService;

    @Autowired
    private TicketDetailCacheService ticketDetailCacheService;


    @Override
    public TicketDetail getTicketDetailById(Long id) {
        // return this.ticketDetailDomainService.getTicketDetailById(id);

        log.info("getTicketDetailById : {}", id);
        return this.ticketDetailCacheService.getTicketDefaultCacheNoVip(id, 5);
    }
}
