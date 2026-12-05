package com.sanitaryware.crm.config;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class StoreCacheEvictorTest {
    @Test
    void evictionWaitsUntilTheTransactionCommits() throws Exception {
        ObjectProvider<CacheManager> cacheManagerProvider = mock(ObjectProvider.class);
        ObjectProvider<RedisConnectionFactory> redisFactoryProvider = mock(ObjectProvider.class);
        CacheManager cacheManager = mock(CacheManager.class);
        RedisCache cache = mock(RedisCache.class);
        CountDownLatch evictionStarted = new CountDownLatch(1);
        when(cacheManagerProvider.getIfAvailable()).thenReturn(cacheManager);
        when(redisFactoryProvider.getIfAvailable()).thenReturn(null);
        when(cacheManager.getCache(CacheConfig.DASHBOARD_STATS_CACHE)).thenReturn(cache);
        doAnswer(invocation -> {
            evictionStarted.countDown();
            return true;
        }).when(cache).evictIfPresent(anyString());

        StoreCacheEvictor evictor = new StoreCacheEvictor(cacheManagerProvider, redisFactoryProvider);
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            evictor.evictDashboardStatsForStore(17L);
            assertTrue(evictionStarted.getCount() == 1, "eviction must wait until commit");
            for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                synchronization.afterCommit();
            }
            assertTrue(evictionStarted.await(1, TimeUnit.SECONDS));
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void redisEvictionDoesNotBlockTheRequestThread() throws Exception {
        ObjectProvider<CacheManager> cacheManagerProvider = mock(ObjectProvider.class);
        ObjectProvider<RedisConnectionFactory> redisFactoryProvider = mock(ObjectProvider.class);
        CacheManager cacheManager = mock(CacheManager.class);
        RedisCache redisCache = mock(RedisCache.class);
        CountDownLatch evictionStarted = new CountDownLatch(1);
        CountDownLatch allowEvictionToFinish = new CountDownLatch(1);
        when(cacheManagerProvider.getIfAvailable()).thenReturn(cacheManager);
        when(redisFactoryProvider.getIfAvailable()).thenReturn(null);
        when(cacheManager.getCache(CacheConfig.DASHBOARD_STATS_CACHE)).thenReturn(redisCache);
        doAnswer(invocation -> {
            evictionStarted.countDown();
            allowEvictionToFinish.await(2, TimeUnit.SECONDS);
            return true;
        }).when(redisCache).evictIfPresent(anyString());

        StoreCacheEvictor evictor = new StoreCacheEvictor(cacheManagerProvider, redisFactoryProvider);
        ExecutorService requestThread = Executors.newSingleThreadExecutor();
        try {
            var completion = requestThread.submit(() -> evictor.evictDashboardStatsForStore(17L));
            completion.get(500, TimeUnit.MILLISECONDS);
            assertTrue(evictionStarted.await(1, TimeUnit.SECONDS));
        } finally {
            allowEvictionToFinish.countDown();
            requestThread.shutdownNow();
        }
    }

    @Test
    void genericCacheEvictionRunsAfterCommitAndOffRequestThread() throws Exception {
        ObjectProvider<CacheManager> cacheManagerProvider = mock(ObjectProvider.class);
        ObjectProvider<RedisConnectionFactory> redisFactoryProvider = mock(ObjectProvider.class);
        CacheManager cacheManager = mock(CacheManager.class);
        RedisCache cache = mock(RedisCache.class);
        CountDownLatch evictionStarted = new CountDownLatch(1);
        CountDownLatch allowEvictionToFinish = new CountDownLatch(1);
        when(cacheManagerProvider.getIfAvailable()).thenReturn(cacheManager);
        when(cacheManager.getCache(CacheConfig.BRANDS_ACTIVE_CACHE)).thenReturn(cache);
        doAnswer(invocation -> {
            evictionStarted.countDown();
            allowEvictionToFinish.await(2, TimeUnit.SECONDS);
            return true;
        }).when(cache).evictIfPresent("store:17:active");

        StoreCacheEvictor evictor = new StoreCacheEvictor(cacheManagerProvider, redisFactoryProvider);
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            evictor.evictCacheEntryAfterCommit(CacheConfig.BRANDS_ACTIVE_CACHE, "store:17:active");
            assertTrue(evictionStarted.getCount() == 1, "eviction must wait until commit");
            for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                synchronization.afterCommit();
            }
            assertTrue(evictionStarted.await(1, TimeUnit.SECONDS));
        } finally {
            allowEvictionToFinish.countDown();
            TransactionSynchronizationManager.setActualTransactionActive(false);
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
