package com.gtk.application.service.order;

/**
 * Các chiến lược trừ tồn kho (dùng để benchmark & so sánh).
 */
public interface TicketOrderAppService {

    /** Level 1 - 1 câu UPDATE có điều kiện {@code stock >= quantity}. */
    boolean decreaseStockLevel1(long ticketId, int quantity);

    /** Level 2 - Pessimistic lock (SELECT ... FOR UPDATE). */
    boolean decreaseStockLevel2(long ticketId, int quantity);

    /** Level 3 - Optimistic CAS trên DB + retry. */
    boolean decreaseStockLevel3CAS(long ticketId, int quantity);

    /** Level 4 - Redis Lua chặn trước, chỉ request "thắng" mới ghi xuống DB. */
    boolean decreaseStockLevel4Lua(long ticketId, int quantity);

    int getStockAvailable(long ticketId);

    /** Nạp tồn kho từ DB lên Redis (warm-up). */
    boolean warmupStockCache(long ticketId);
}
