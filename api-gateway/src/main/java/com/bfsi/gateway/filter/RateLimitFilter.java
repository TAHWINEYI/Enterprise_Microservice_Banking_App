package com.bfsi.gateway.filter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Sliding-window rate limiter backed by Redis.
 * Default: 100 requests per minute per authenticated user (or IP for public endpoints).
 */
@Slf4j
@Component
public class RateLimitFilter extends AbstractGatewayFilterFactory<RateLimitFilter.Config> {

    private static final int    DEFAULT_LIMIT    = 100;
    private static final long   WINDOW_SECONDS   = 60;
    private static final String KEY_PREFIX       = "ratelimit:";

    private final ReactiveStringRedisTemplate redis;

    public RateLimitFilter(ReactiveStringRedisTemplate redis) {
        super(Config.class);
        this.redis = redis;
    }

    @Override
    public GatewayFilter apply(Config config) {
        int limit = config.limit > 0 ? config.limit : DEFAULT_LIMIT;

        return (exchange, chain) -> {
            String userId = exchange.getRequest().getHeaders().getFirst("X-Auth-User-Id");
            String ip     = exchange.getRequest().getRemoteAddress() != null
                            ? exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()
                            : "unknown";
            String key = KEY_PREFIX + (userId != null ? userId : ip);

            return redis.opsForValue().increment(key)
                .flatMap(count -> {
                    if (count == 1) {
                        // First request in this window — set TTL
                        return redis.expire(key, Duration.ofSeconds(WINDOW_SECONDS))
                            .thenReturn(count);
                    }
                    return reactor.core.publisher.Mono.just(count);
                })
                .flatMap(count -> {
                    exchange.getResponse().getHeaders().add("X-RateLimit-Limit",     String.valueOf(limit));
                    exchange.getResponse().getHeaders().add("X-RateLimit-Remaining", String.valueOf(Math.max(0, limit - count)));

                    if (count > limit) {
                        log.warn("[GW] Rate limit exceeded for key={}, count={}", key, count);
                        exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
                        exchange.getResponse().getHeaders().add("Retry-After", String.valueOf(WINDOW_SECONDS));
                        return exchange.getResponse().setComplete();
                    }
                    return chain.filter(exchange);
                })
                .onErrorResume(e -> {
                    // Fail open — if Redis is unavailable, allow the request
                    log.error("[GW] Rate limit Redis error (fail-open): {}", e.getMessage());
                    return chain.filter(exchange);
                });
        };
    }

    public static class Config {
        private int limit = DEFAULT_LIMIT;
        public int getLimit() { return limit; }
        public void setLimit(int limit) { this.limit = limit; }
    }
}
