package com.gtk.domain.service.impl;

import com.gtk.domain.repository.TicketOrderRepository;
import com.gtk.domain.service.TicketOrderDomainService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class TicketOrderDomainServiceImpl implements TicketOrderDomainService {

    @Autowired
    private TicketOrderRepository ticketOrderRepository;

    @Override
    public boolean decreaseStockLevel1(long ticketId, int quantity) {
        validateQuantity(quantity);
        return ticketOrderRepository.decreaseStockLevel1(ticketId, quantity);
    }

    @Override
    public boolean decreaseStockLevel2(long ticketId, int quantity) {
        validateQuantity(quantity);
        return ticketOrderRepository.decreaseStockLevel2(ticketId, quantity);
    }

    @Override
    public boolean decreaseStockLevel3CAS(long ticketId, int oldStockAvailable, int quantity) {
        validateQuantity(quantity);
        if (oldStockAvailable < quantity) {
            return false;
        }
        return ticketOrderRepository.decreaseStockLevel3CAS(ticketId, oldStockAvailable, quantity);
    }

    @Override
    public int getStockAvailable(long ticketId) {
        return ticketOrderRepository.getStockAvailable(ticketId);
    }

    /** Business rule của Domain: số lượng đặt phải > 0. */
    private void validateQuantity(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be greater than 0");
        }
    }
}
