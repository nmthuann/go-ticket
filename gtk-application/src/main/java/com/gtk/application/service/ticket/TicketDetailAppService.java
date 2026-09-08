package com.gtk.application.service.ticket;

import com.gtk.domain.model.entity.TicketDetail;

public interface TicketDetailAppService {
    TicketDetail getTicketDetailById(Long id);
}
