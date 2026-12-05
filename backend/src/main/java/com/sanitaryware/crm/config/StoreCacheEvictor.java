package com.sanitaryware.crm.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Evicts only the active store's cached dashboard entries so mutations in one tenant
 * never invalidate or interfere with another tenant's cache.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class StoreCacheEvictor {

    private final ObjectProvider<CacheManager> cacheManagerProvider;
    private final ObjectProvider<RedisConnectionFactory> redisConnectionFactoryProvider;

    public void evictDashboardStatsForStore(Long storeId) {
        if (storeId == null) {
            return;
        }
        CacheManager cacheManager = cacheManagerProvider.getIfAvailable();
        if (cacheManager == null) {
            return;
        }
        Cache cache = cacheManager.getCache(CacheConfig.DASHBOARD_STATS_CACHE);
        if (cache == null) {
            return;
        }

        String prefix = "store:" + storeId + ":";
        Object nativeCache = cache.getNativeCache();
        if (nativeCache instanceof com.github.benmanes.caffeine.cache.Cache<?, ?> caffeineCache) {
            caffeineCache.asMap().keySet().removeIf(k -> k != null && k.toString().startsWith(prefix));
            return;
        }

        if (cache instanceof RedisCache) {
            RedisConnectionFactory redisFactory = redisConnectionFactoryProvider.getIfAvailable();
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            String username = auth != null ? auth.getName() : null;
            CompletableFuture.runAsync(() -> evictRedisDashboardEntries(cache, redisFactory, prefix, username));
            return;
        }

        // Known role keys + current principal key for Spring Cache implementations without map iteration
        cache.evictIfPresent(prefix + "ADMIN");
        cache.evictIfPresent(prefix + "MANAGER");
        cache.evictIfPresent(prefix + "WAREHOUSE");
        cache.evictIfPresent(prefix + "ANON");
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getName() != null) {
            cache.evictIfPresent(prefix + "SALES:" + auth.getName());
        }

        RedisConnectionFactory redisFactory = redisConnectionFactoryProvider.getIfAvailable();
        if (redisFactory != null) {
            String pattern = CacheConfig.DASHBOARD_STATS_CACHE + "::" + prefix + "*";
            try (RedisConnection connection = redisFactory.getConnection();
                 Cursor<byte[]> cursor = connection.keyCommands().scan(
                         ScanOptions.scanOptions().match(pattern).count(200).build())) {
                List<byte[]> keys = new ArrayList<>();
                while (cursor.hasNext()) {
                    keys.add(cursor.next());
                }
                if (!keys.isEmpty()) {
                    connection.keyCommands().del(keys.toArray(new byte[0][]));
                }
            } catch (Exception ex) {
                log.debug("Redis scan eviction skipped for {}: {}", new String(pattern.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8), ex.getMessage());
            }
        }
    }

    private void evictRedisDashboardEntries(
            Cache cache, RedisConnectionFactory redisFactory, String prefix, String username) {
        try {
            cache.evictIfPresent(prefix + "ADMIN");
            cache.evictIfPresent(prefix + "MANAGER");
            cache.evictIfPresent(prefix + "WAREHOUSE");
            cache.evictIfPresent(prefix + "ANON");
            if (username != null) {
                cache.evictIfPresent(prefix + "SALES:" + username);
            }

            if (redisFactory == null) return;
            String pattern = CacheConfig.DASHBOARD_STATS_CACHE + "::" + prefix + "*";
            try (RedisConnection connection = redisFactory.getConnection();
                 Cursor<byte[]> cursor = connection.keyCommands().scan(
                         ScanOptions.scanOptions().match(pattern).count(200).build())) {
                List<byte[]> keys = new ArrayList<>();
                while (cursor.hasNext()) keys.add(cursor.next());
                if (!keys.isEmpty()) connection.keyCommands().del(keys.toArray(new byte[0][]));
            }
        } catch (Exception ex) {
            // Redis invalidation is best effort; short cache TTLs bound stale dashboard data.
            log.debug("Redis dashboard eviction skipped for {}: {}", prefix, ex.getMessage());
        }
    }
}
