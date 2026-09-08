package com.gtk.domain.service.impl;

import com.gtk.domain.model.entity.TicketDetail;
import com.gtk.domain.repository.TicketDetailRepository;
import com.gtk.domain.service.TicketDetailDomainService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class TicketDetailDomainServiceImpl implements TicketDetailDomainService {

    @Autowired
    private TicketDetailRepository ticketDetailRepository;

    @Override
    public TicketDetail getTicketDetailById(Long id) {
        return this.ticketDetailRepository.findById(id).orElse(null);
    }
}
