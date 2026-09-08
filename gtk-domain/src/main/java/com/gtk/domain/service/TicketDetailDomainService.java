package com.gtk.domain.service;

import com.gtk.domain.model.entity.TicketDetail;

public interface TicketDetailDomainService {
    TicketDetail getTicketDetailById(Long id);
}
