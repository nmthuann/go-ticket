package com.gtk.application.model;

import lombok.Data;

import java.util.Date;

/**
 * DTO trả ra ngoài (Controller). Không lộ Entity của Domain ra API.
 */
@Data
public class TicketDetailDTO {

    private Long id;
    private String name;
    private int stockInitial;
    private int stockAvailable;
    private boolean isStockPrepared;
    private Long priceOriginal;
    private Long priceFlash;
    private Date saleStartTime;
    private Date saleEndTime;
    private int status;
    private Long activityId;
    /** Version của bản cache - client gửi lại để biết dữ liệu local cache còn mới hay không. */
    private Long version;
}
