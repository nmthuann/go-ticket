package com.gtk.infrastructure.cache.redis;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

public interface RedisInfraService {
    void setString(String key, String value);
    String getString(String key);

    void setObject(String key, Object value);
    <T> T getObject(String key, Class<T> targetClass);

    // set string with TTL
    void setString(String key, String value, long timeout, TimeUnit unit);
    void setString(String key, String value, Duration ttl);

    // set object with TTL
    void setObject(String key, Object value, long timeout, TimeUnit unit);
    void setObject(String key, Object value, Duration ttl);

    // delete redis by key
    void delete(String key);

    // check remaining TTL of a key (thường hữu ích khi làm cache có TTL)
    Long getExpire(String key, TimeUnit unit);

    // gia hạn TTL cho key đã tồn tại
    boolean expire(String key, long timeout, TimeUnit unit);

    // số nguyên (dùng cho tồn kho trên cache)
    void setInt(String key, int value);

    /** @return giá trị số nguyên, hoặc {@code null} nếu key không tồn tại / không phải số. */
    Integer getInt(String key);

    /**
     * Chạy 1 Lua script trên Redis. Toàn bộ script được Redis thực thi nguyên tử (atomic),
     * không lệnh nào khác chen vào giữa -> dùng cho "check-then-act" như trừ tồn kho.
     */
    <T> T executeScript(String luaScript, Class<T> resultType, List<String> keys, Object... args);
}

