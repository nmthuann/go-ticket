package com.gtk.controller.http;

import com.gtk.application.service.order.TicketOrderAppService;
import com.gtk.controller.model.enums.ResultCode;
import com.gtk.controller.model.enums.ResultUtil;
import com.gtk.controller.model.vo.ResultMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API đặt vé - cho phép chọn chiến lược trừ tồn kho để benchmark.
 * <pre>
 * level=1 : UPDATE có điều kiện (stock >= q)
 * level=2 : Pessimistic lock (SELECT ... FOR UPDATE)
 * level=3 : Optimistic CAS + retry
 * level=4 : Redis Lua (atomic) chặn trước, rồi mới ghi DB
 * </pre>
 */
@RestController
@RequestMapping("/order")
public class TicketOrderController {

    @Autowired
    private TicketOrderAppService ticketOrderAppService;

    @PostMapping("/{ticketId}")
    public ResultMessage<Boolean> order(
            @PathVariable("ticketId") Long ticketId,
            @RequestParam(name = "quantity", defaultValue = "1") int quantity,
            @RequestParam(name = "level", defaultValue = "4") int level
    ) {
        if (quantity <= 0) {
            return ResultUtil.error(ResultCode.PARAMS_ERROR);
        }
        boolean ok = switch (level) {
            case 1 -> ticketOrderAppService.decreaseStockLevel1(ticketId, quantity);
            case 2 -> ticketOrderAppService.decreaseStockLevel2(ticketId, quantity);
            case 3 -> ticketOrderAppService.decreaseStockLevel3CAS(ticketId, quantity);
            case 4 -> ticketOrderAppService.decreaseStockLevel4Lua(ticketId, quantity);
            default -> throw new IllegalArgumentException(ResultCode.ORDER_LEVEL_INVALID.message());
        };
        return ok ? ResultUtil.data(true) : ResultUtil.error(ResultCode.TICKET_STOCK_NOT_ENOUGH);
    }

    @GetMapping("/{ticketId}/stock")
    public ResultMessage<Integer> stock(@PathVariable("ticketId") Long ticketId) {
        return ResultUtil.data(ticketOrderAppService.getStockAvailable(ticketId));
    }

    /** Nạp tồn kho từ MySQL lên Redis (bắt buộc trước khi dùng level=4 để có hiệu quả). */
    @PostMapping("/{ticketId}/warmup")
    public ResultMessage<Boolean> warmup(@PathVariable("ticketId") Long ticketId) {
        return ticketOrderAppService.warmupStockCache(ticketId)
                ? ResultUtil.data(true)
                : ResultUtil.error(ResultCode.TICKET_WARMUP_ERROR);
    }
}
