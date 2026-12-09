package com.gtk.application.service.ticket;

import com.gtk.application.model.TicketDetailDTO;

public interface TicketDetailAppService {

    /**
     * @param version version client đang giữ (có thể null). Dùng để quyết định đọc Local cache hay Redis.
     * @return DTO hoặc {@code null} nếu vé không tồn tại / đang bận lock.
     */
    TicketDetailDTO getTicketDetailById(Long ticketId, Long version);

    /** Sau khi có người đặt vé: xoá Local cache + Redis để lần đọc sau lấy dữ liệu mới. */
    boolean orderTicketByUser(Long ticketId);
}
