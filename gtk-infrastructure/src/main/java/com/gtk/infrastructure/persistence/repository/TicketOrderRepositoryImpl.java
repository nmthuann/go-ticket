package com.gtk.infrastructure.persistence.repository;

import com.gtk.domain.model.entity.TicketDetail;
import com.gtk.domain.repository.TicketOrderRepository;
import com.gtk.infrastructure.persistence.mapper.TicketOrderJpaMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.Optional;

/**
 * Adapter: hiện thực Port {@link TicketOrderRepository} của Domain bằng Spring Data JPA.
 */
@Repository
@Slf4j
public class TicketOrderRepositoryImpl implements TicketOrderRepository {

    @Autowired
    private TicketOrderJpaMapper ticketOrderJpaMapper;

    @Override
    public boolean decreaseStockLevel1(long ticketId, int quantity) {
        log.debug("decreaseStockLevel1 ticketId={}, quantity={}", ticketId, quantity);
        return ticketOrderJpaMapper.decreaseStockLevel1(ticketId, quantity) > 0;
    }

    @Override
    @Transactional
    public boolean decreaseStockLevel2(long ticketId, int quantity) {
        log.debug("decreaseStockLevel2 (FOR UPDATE) ticketId={}, quantity={}", ticketId, quantity);
        Optional<TicketDetail> locked = ticketOrderJpaMapper.findByIdForUpdate(ticketId);
        if (locked.isEmpty()) {
            return false;
        }
        TicketDetail ticket = locked.get();
        if (ticket.getStockAvailable() < quantity) {
            return false;
        }
        // Dòng đang bị khoá đến khi transaction commit -> không ai chen vào giữa đọc & ghi.
        ticket.setStockAvailable(ticket.getStockAvailable() - quantity)
                .setUpdatedAt(new Date());
        return true; // dirty checking: Hibernate tự flush UPDATE khi commit
    }

    @Override
    public boolean decreaseStockLevel3CAS(long ticketId, int oldStockAvailable, int quantity) {
        log.debug("decreaseStockLevel3CAS ticketId={}, old={}, quantity={}", ticketId, oldStockAvailable, quantity);
        return ticketOrderJpaMapper.decreaseStockLevel3CAS(ticketId, oldStockAvailable, quantity) > 0;
    }

    @Override
    public int getStockAvailable(long ticketId) {
        Integer stock = ticketOrderJpaMapper.getStockAvailable(ticketId);
        return stock == null ? 0 : stock;
    }
}
