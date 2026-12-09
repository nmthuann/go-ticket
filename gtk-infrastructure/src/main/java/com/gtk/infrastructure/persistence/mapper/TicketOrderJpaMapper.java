package com.gtk.infrastructure.persistence.mapper;

import com.gtk.domain.model.entity.TicketDetail;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface TicketOrderJpaMapper extends JpaRepository<TicketDetail, Long> {

    /**
     * Lấy tồn kho hiện tại. Trả về {@code null} nếu vé không tồn tại.
     */
    @Query("SELECT t.stockAvailable FROM TicketDetail t WHERE t.id = :ticketId")
    Integer getStockAvailable(@Param("ticketId") Long ticketId);

    /**
     * Level 0 - KHÔNG an toàn (chỉ để demo oversell khi benchmark):
     * trừ thẳng, không kiểm tra điều kiện -> tồn kho có thể âm.
     */
    @Modifying
    @Transactional
    @Query("UPDATE TicketDetail t SET t.updatedAt = CURRENT_TIMESTAMP, " +
            "t.stockAvailable = t.stockAvailable - :quantity " +
            "WHERE t.id = :ticketId")
    int decreaseStockLevel0(@Param("ticketId") Long ticketId,
                            @Param("quantity") int quantity);

    /**
     * Level 1 - Conditional atomic update: chỉ trừ khi còn đủ hàng.
     */
    @Modifying
    @Transactional
    @Query("UPDATE TicketDetail t SET t.updatedAt = CURRENT_TIMESTAMP, " +
            "t.stockAvailable = t.stockAvailable - :quantity " +
            "WHERE t.id = :ticketId AND t.stockAvailable >= :quantity")
    int decreaseStockLevel1(@Param("ticketId") Long ticketId,
                            @Param("quantity") int quantity);

    /**
     * Level 2 - Pessimistic lock: SELECT ... FOR UPDATE.
     * Phải được gọi bên trong 1 transaction đang mở.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TicketDetail t WHERE t.id = :ticketId")
    Optional<TicketDetail> findByIdForUpdate(@Param("ticketId") Long ticketId);

    /**
     * Level 3 - CAS: chỉ cập nhật khi giá trị trong DB vẫn bằng giá trị đã đọc (oldStockAvailable).
     */
    @Modifying
    @Transactional
    @Query("UPDATE TicketDetail t SET t.updatedAt = CURRENT_TIMESTAMP, " +
            "t.stockAvailable = :oldStockAvailable - :quantity " +
            "WHERE t.id = :ticketId AND t.stockAvailable = :oldStockAvailable")
    int decreaseStockLevel3CAS(@Param("ticketId") Long ticketId,
                               @Param("oldStockAvailable") int oldStockAvailable,
                               @Param("quantity") int quantity);
}
