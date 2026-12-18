package com.dvineservice.event;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** ProcessedEventStore backed by Redis SET NX with an expiry, shared by every backend instance. */
@Component
@ConditionalOnProperty(name = "dvine.events.kafka.enabled", havingValue = "true")
public class RedisProcessedEventStore implements ProcessedEventStore {

    private static final String PREFIX = "dvine:processed-event:";
    private static final Duration TTL = Duration.ofDays(7);

    private final StringRedisTemplate redis;

    public RedisProcessedEventStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean claim(String key) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(PREFIX + key, "1", TTL));
    }

    @Override
    public void release(String key) {
        redis.delete(PREFIX + key);
    }
}
