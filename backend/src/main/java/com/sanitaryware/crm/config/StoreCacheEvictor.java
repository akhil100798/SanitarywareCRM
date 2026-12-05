package com.sanitaryware.crm.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth != null ? auth.getName() : null;
        Runnable scheduleEviction = () -> CompletableFuture.runAsync(
                () -> evictDashboardStatsForStoreNow(storeId, username));

        runAfterCommit(scheduleEviction);
    }

    /** Evicts a single tenant-scoped cache entry away from the request thread. */
    public void evictCacheEntryAfterCommit(String cacheName, String cacheKey) {
        if (cacheName == null || cacheName.isBlank() || cacheKey == null || cacheKey.isBlank()) {
            return;
        }

        runAfterCommit(() -> CompletableFuture.runAsync(() -> {
            try {
                CacheManager cacheManager = cacheManagerProvider.getIfAvailable();
                Cache cache = cacheManager != null ? cacheManager.getCache(cacheName) : null;
                if (cache != null) {
                    cache.evictIfPresent(cacheKey);
                }
            } catch (Exception ex) {
                log.debug("Cache eviction skipped for {}:{}: {}", cacheName, cacheKey, ex.getMessage());
            }
        }));
    }

    private void runAfterCommit(Runnable scheduleEviction) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    scheduleEviction.run();
                }
            });
            return;
        }

        scheduleEviction.run();
    }

    private void evictDashboardStatsForStoreNow(Long storeId, String username) {
        String prefix = "store:" + storeId + ":";
        try {
            CacheManager cacheManager = cacheManagerProvider.getIfAvailable();
            if (cacheManager == null) {
                return;
            }
            Cache cache = cacheManager.getCache(CacheConfig.DASHBOARD_STATS_CACHE);
            if (cache == null) {
                return;
            }

            Object nativeCache = cache.getNativeCache();
            if (nativeCache instanceof com.github.benmanes.caffeine.cache.Cache<?, ?> caffeineCache) {
                caffeineCache.asMap().keySet().removeIf(k -> k != null && k.toString().startsWith(prefix));
                return;
            }

            // Known role keys + current principal key for Spring Cache implementations without map iteration
            cache.evictIfPresent(prefix + "ADMIN");
            cache.evictIfPresent(prefix + "MANAGER");
            cache.evictIfPresent(prefix + "WAREHOUSE");
            cache.evictIfPresent(prefix + "ANON");
            if (username != null) {
                cache.evictIfPresent(prefix + "SALES:" + username);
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
                    log.debug("Redis scan eviction skipped for {}: {}", pattern, ex.getMessage());
                }
            }
        } catch (Exception ex) {
            // Cache invalidation is best effort; short cache TTLs bound stale dashboard data.
            log.debug("Dashboard eviction skipped for {}: {}", prefix, ex.getMessage());
        }
    }
}
