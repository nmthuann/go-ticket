package com.gtk.controller.model.enums;

/**
 * Mã trạng thái trả về.
 * Chữ số đầu: 1: Vé/Sản phẩm; 2: Người dùng; 3: Giao dịch/Đơn hàng; 8: Khác.
 */
public enum ResultCode {

    SUCCESS(200, "Thành công"),
    ERROR(400, "Máy chủ bận, vui lòng thử lại sau"),
    PARAMS_ERROR(4002, "Tham số bất thường"),

    /* Hệ thống */
    RATE_LIMIT_ERROR(1003, "Truy cập quá thường xuyên, vui lòng thử lại sau"),
    SERVICE_UNAVAILABLE(1004, "Dịch vụ tạm thời gián đoạn, vui lòng thử lại sau"),

    /* Người dùng */
    USER_SESSION_EXPIRED(20004, "Phiên đăng nhập của người dùng đã hết hạn, vui lòng đăng nhập lại"),
    USER_PERMISSION_ERROR(20005, "Quyền hạn không đủ"),
    USER_NOT_FOUND(20002, "Người dùng không tồn tại hoặc tài khoản đã bị vô hiệu hóa"),

    /* Vé */
    TICKET_NOT_EXIST(11001, "Vé không tồn tại hoặc hệ thống đang bận, vui lòng thử lại"),
    TICKET_STOCK_NOT_ENOUGH(11011, "Số lượng vé còn lại không đủ"),
    TICKET_WARMUP_ERROR(11018, "Nạp tồn kho lên cache thất bại"),

    /* Đơn hàng */
    ORDER_LEVEL_INVALID(30001, "Chiến lược trừ tồn kho không hợp lệ (1-4)"),
    ;

    private final Integer code;
    private final String message;

    ResultCode(Integer code, String message) {
        this.code = code;
        this.message = message;
    }

    public Integer code() {
        return this.code;
    }

    public String message() {
        return this.message;
    }
}
