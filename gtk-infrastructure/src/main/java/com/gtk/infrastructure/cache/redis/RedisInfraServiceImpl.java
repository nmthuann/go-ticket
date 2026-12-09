package com.gtk.infrastructure.cache.redis;

import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

// triển khai cache -> tipsjavascript khuyên không nên thêm ttl
// vì giữ cho nó sống cho đến khi kết thúc event và chính mình tự tay kill nó đi

@Service
public class RedisInfraServiceImpl  implements RedisInfraService {
    // Lombok @Slf4j không dùng được: từ JDK 23 javac không còn tự tìm annotation processor trên classpath
    private static final Logger log = LoggerFactory.getLogger(RedisInfraServiceImpl.class);

    @Resource
    private RedisTemplate<String, Object> redisTemplate;

    // JsonMapper (Jackson 3) là thread-safe và immutable -> dùng chung 1 bean,
    // không new lại mỗi lần gọi. Bean này do Spring Boot tự cấu hình
    // (JacksonAutoConfiguration#jacksonJsonMapper) nên tôn trọng cấu hình spring.jackson.* trong application.yml
    private final JsonMapper jsonMapper;

    public RedisInfraServiceImpl(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    @Override
    public void setString(String key, String value) {
        if (!StringUtils.hasLength(key)) { // null or ''
            return;
        }
        set(key, value, null);
    }

    @Override
    public String getString(String key) {
        return Optional.ofNullable(redisTemplate.opsForValue().get(key))
                .map(String::valueOf)
                .orElse(null);
    }

    @Override
    public void setObject(String key, Object value) {
        if (!StringUtils.hasLength(key)) { // null or ''
            return;
        }
        set(key, value, null);
    }

    @Override
    public <T> T getObject(String key, Class<T> targetClass) {
        Object result = redisTemplate.opsForValue().get(key);
        if (result == null) {
            return null;
        }

        // Giá trị đã đúng kiểu (serializer trả thẳng object) -> khỏi map lại
        if (targetClass.isInstance(result)) {
            return targetClass.cast(result);
        }

        // Nếu kết quả là một LinkedHashMap
        if (result instanceof Map) {
            try {
                // Chuyển đổi LinkedHashMap thành đối tượng mục tiêu
                return jsonMapper.convertValue(result, targetClass);
            } catch (IllegalArgumentException e) {
                log.error("getObject - convert Map to {} failed, key={}: {}", targetClass.getSimpleName(), key, e.getMessage());
                return null;
            }
        }

        // Nếu result là String, thực hiện chuyển đổi bình thường
        if (result instanceof String json) {
            try {
                return jsonMapper.readValue(json, targetClass);
            } catch (JacksonException e) { // Jackson 3: exception là unchecked
                log.error("getObject - read JSON to {} failed, key={}: {}", targetClass.getSimpleName(), key, e.getMessage());
                return null;
            }
        }

        log.warn("getObject - kiểu không hỗ trợ {} cho key={}", result.getClass().getName(), key);
        return null;
    }

    @Override
    public void setString(String key, String value, long timeout, TimeUnit unit) {
        if (!StringUtils.hasLength(key)) {
            return;
        }
        set(key, value, toDuration(timeout, unit));
    }

    @Override
    public void setString(String key, String value, Duration ttl) {
        if (!StringUtils.hasLength(key)) {
            return;
        }
        set(key, value, ttl);
    }

    @Override
    public void setObject(String key, Object value, long timeout, TimeUnit unit) {
        if (!StringUtils.hasLength(key)) {
            return;
        }
        set(key, value, toDuration(timeout, unit));
    }

    @Override
    public void setObject(String key, Object value, Duration ttl) {
        if (!StringUtils.hasLength(key)) {
            return;
        }
        set(key, value, ttl);
    }

    @Override
    public void delete(String key) {
        if (!StringUtils.hasLength(key)) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (RuntimeException e) {
            // Redis chết thì không được kéo sập luồng nghiệp vụ - cache là best-effort
            log.error("delete failed, key={}: {}", key, e.getMessage());
        }
    }

    @Override
    public Long getExpire(String key, TimeUnit unit) {
        if (!StringUtils.hasLength(key)) {
            return null;
        }
        try {
            // Redis trả -2 nếu key không tồn tại, -1 nếu key tồn tại nhưng không có TTL
            return redisTemplate.getExpire(key, unit);
        } catch (RuntimeException e) {
            log.error("getExpire failed, key={}: {}", key, e.getMessage());
            return null;
        }
    }

    @Override
    public boolean expire(String key, long timeout, TimeUnit unit) {
        if (!StringUtils.hasLength(key)) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.expire(key, timeout, unit));
        } catch (RuntimeException e) {
            log.error("expire failed, key={}: {}", key, e.getMessage());
            return false;
        }
    }

    @Override
    public void setInt(String key, int value) {
        if (!StringUtils.hasLength(key)) {
            return;
        }
        set(key, value, null);
    }

    @Override
    public Integer getInt(String key) {
        if (!StringUtils.hasLength(key)) {
            return null;
        }
        Object result;
        try {
            result = redisTemplate.opsForValue().get(key);
        } catch (RuntimeException e) {
            log.error("getInt failed, key={}: {}", key, e.getMessage());
            return null;
        }
        if (result instanceof Number number) {
            return number.intValue();
        }
        if (result instanceof String text) {
            try {
                return Integer.valueOf(text.trim());
            } catch (NumberFormatException e) {
                log.warn("getInt - value is not a number, key={}", key);
            }
        }
        return null;
    }

    @Override
    public <T> T executeScript(String luaScript, Class<T> resultType, List<String> keys, Object... args) {
        DefaultRedisScript<T> script = new DefaultRedisScript<>(luaScript, resultType);
        return redisTemplate.execute(script, keys, args);
    }

    /** Ghi 1 lệnh duy nhất (SET ... PX) khi có ttl, tránh SET rồi EXPIRE thành 2 round-trip và hở race. */
    private void set(String key, Object value, Duration ttl) {
        try {
            if (ttl == null || ttl.isZero() || ttl.isNegative()) {
                redisTemplate.opsForValue().set(key, value);
            } else {
                redisTemplate.opsForValue().set(key, value, ttl);
            }
        } catch (RuntimeException e) {
            log.error("set failed, key={}: {}", key, e.getMessage());
        }
    }

    private Duration toDuration(long timeout, TimeUnit unit) {
        return unit == null ? null : Duration.ofMillis(unit.toMillis(timeout));
    }
}
