package com.gtk.controller.model.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * Khung response thống nhất cho mọi API.
 */
@Data
public class ResultMessage<T> implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Cờ thành công */
    private boolean success;

    /** Thông báo */
    private String message;

    /** Mã trả về */
    private Integer code;

    /** Dấu thời gian */
    private long timestamp = System.currentTimeMillis();

    /** Dữ liệu kết quả */
    private T result;
}
