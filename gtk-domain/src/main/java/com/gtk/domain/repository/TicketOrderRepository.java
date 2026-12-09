package com.gtk.domain.repository;

/**
 * Port (cổng ra) của Domain cho nghiệp vụ trừ tồn kho vé.
 * Domain chỉ định nghĩa "cần gì", Infrastructure quyết định "làm thế nào" (JPA, SQL, ...).
 */
public interface TicketOrderRepository {

    /**
     * Level 1 - Conditional atomic update:
     * {@code UPDATE ... SET stock = stock - q WHERE id = ? AND stock >= q}.
     * Một câu SQL duy nhất, MySQL tự khoá dòng (row lock) nên không bao giờ bán âm.
     */
    boolean decreaseStockLevel1(long ticketId, int quantity);

    /**
     * Level 2 - Pessimistic lock: {@code SELECT ... FOR UPDATE} rồi mới trừ trong cùng 1 transaction.
     */
    boolean decreaseStockLevel2(long ticketId, int quantity);

    /**
     * Level 3 - CAS (Compare-And-Set / optimistic):
     * {@code UPDATE ... SET stock = old - q WHERE id = ? AND stock = old}.
     * Thành công chỉ khi tồn kho chưa bị ai đổi kể từ lúc đọc.
     */
    boolean decreaseStockLevel3CAS(long ticketId, int oldStockAvailable, int quantity);

    int getStockAvailable(long ticketId);
}
