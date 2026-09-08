package com.gtk.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;

import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class RedisConfig {

    /**
     * Generic type phải khớp với chỗ inject trong RedisInfraServiceImpl (RedisTemplate<String, Object>).
     * <p>
     * Mặc định RedisTemplate dùng JdkSerializationRedisSerializer: key/value nằm trong Redis dưới dạng
     * nhị phân (không đọc được bằng redis-cli) và mọi value bắt buộc phải implements Serializable.
     * Ở đây thay bằng String cho key + JSON (Jackson 3) cho value.
     */
    @Bean
    RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory, JsonMapper jsonMapper) {
        // Dùng lại JsonMapper của Spring (tôn trọng spring.jackson.*) nhưng tắt indent:
        // JSON nằm trong Redis không cần xuống dòng cho đẹp, chỉ tốn thêm bộ nhớ.
        JsonMapper cacheMapper = jsonMapper.rebuild()
                .disable(SerializationFeature.INDENT_OUTPUT)
                .build();

        RedisSerializer<String> keySerializer = RedisSerializer.string();
        // Cố ý KHÔNG bật default typing (@class) -> tránh lỗ hổng polymorphic deserialization
        // khi có ai đó ghi được vào Redis. Đổi lại POJO đọc lên là Map,
        // và RedisInfraServiceImpl#getObject sẽ tự convert về targetClass.
        GenericJacksonJsonRedisSerializer valueSerializer = new GenericJacksonJsonRedisSerializer(cacheMapper);

        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(keySerializer);
        template.setHashKeySerializer(keySerializer);
        template.setValueSerializer(valueSerializer);
        template.setHashValueSerializer(valueSerializer);
        template.afterPropertiesSet();
        return template;
    }
}
