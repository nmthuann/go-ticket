package com.gtk.controller.http;

import com.gtk.application.model.TicketDetailDTO;
import com.gtk.application.service.ticket.TicketDetailAppService;
import com.gtk.controller.model.enums.ResultCode;
import com.gtk.controller.model.enums.ResultUtil;
import com.gtk.controller.model.vo.ResultMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/ticket")
@Slf4j
public class TicketDetailController {

    @Autowired
    private TicketDetailAppService ticketDetailAppService;

    /**
     * Endpoint giả lập tác vụ chậm 1s - dùng để so sánh throughput Platform thread vs Virtual thread.
     */
    @GetMapping("/ping/java")
    public Map<String, String> ping() throws InterruptedException {
        Thread.sleep(1000);
        return Map.of("status", "OK", "thread", Thread.currentThread().toString());
    }

    /**
     * Xem chi tiết vé (đi qua Local cache -> Redis -> Lock -> MySQL).
     *
     * @param version version client đang giữ (lấy từ lần gọi trước), có thể bỏ trống
     */
    @GetMapping("/{ticketId}/detail/{detailId}")
    public ResultMessage<TicketDetailDTO> getTicketDetail(
            @PathVariable("ticketId") Long ticketId,
            @PathVariable("detailId") Long detailId,
            @RequestParam(name = "version", required = false) Long version
    ) {
        TicketDetailDTO dto = ticketDetailAppService.getTicketDetailById(detailId, version);
        if (dto == null) {
            return ResultUtil.error(ResultCode.TICKET_NOT_EXIST);
        }
        return ResultUtil.data(dto);
    }

    /**
     * Mô phỏng sau khi user đặt vé: xoá cache (L1 + L2) để lần đọc sau lấy dữ liệu mới.
     */
    @GetMapping("/{ticketId}/detail/{detailId}/order")
    public ResultMessage<Boolean> orderTicketByUser(
            @PathVariable("ticketId") Long ticketId,
            @PathVariable("detailId") Long detailId
    ) {
        return ResultUtil.data(ticketDetailAppService.orderTicketByUser(detailId));
    }
}
