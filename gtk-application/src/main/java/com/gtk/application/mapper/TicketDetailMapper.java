package com.gtk.application.mapper;

import com.gtk.application.model.TicketDetailDTO;
import com.gtk.domain.model.entity.TicketDetail;
import org.springframework.beans.BeanUtils;

public final class TicketDetailMapper {

    private TicketDetailMapper() {
    }

    public static TicketDetailDTO mapperToTicketDetailDTO(TicketDetail ticketDetail) {
        if (ticketDetail == null) {
            return null;
        }
        TicketDetailDTO ticketDetailDTO = new TicketDetailDTO();
        BeanUtils.copyProperties(ticketDetail, ticketDetailDTO);
        return ticketDetailDTO;
    }
}
