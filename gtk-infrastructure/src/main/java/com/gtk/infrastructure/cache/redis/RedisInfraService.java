package com.gtk.infrastructure.cache.redis;

import java.time.Duration;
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
}

