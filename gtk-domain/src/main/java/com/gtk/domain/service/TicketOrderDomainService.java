package com.gtk.domain.service;

public interface TicketOrderDomainService {

    boolean decreaseStockLevel1(long ticketId, int quantity);

    boolean decreaseStockLevel2(long ticketId, int quantity);

    boolean decreaseStockLevel3CAS(long ticketId, int oldStockAvailable, int quantity);

    int getStockAvailable(long ticketId);
}
