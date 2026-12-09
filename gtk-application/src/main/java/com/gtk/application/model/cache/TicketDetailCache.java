package com.gtk.application.model.cache;

import com.gtk.domain.model.entity.TicketDetail;
import lombok.Data;

/**
 * Wrapper lưu trong cache (Local + Redis): dữ liệu + version.
 * <p>
 * {@code ticketDetail == null} nghĩa là "đã hỏi DB và không có" -> vẫn cache lại (null-object)
 * để chống Cache Penetration (request liên tục vào id không tồn tại sẽ không xuyên xuống DB).
 */
@Data
public class TicketDetailCache {

    private Long version;
    private TicketDetail ticketDetail;

    public TicketDetailCache withClone(TicketDetail ticketDetail) {
        this.ticketDetail = ticketDetail;
        return this;
    }

    public TicketDetailCache withVersion(Long version) {
        this.version = version;
        return this;
    }
}
