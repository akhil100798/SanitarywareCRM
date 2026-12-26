package com.sanitaryware.crm.config;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.time.Duration;
import java.util.Map;

/**
 * Configures Spring Cache with Redis when enabled/available and automatic Caffeine fallback.
 */
@Configuration
@EnableCaching
@Slf4j
public class CacheConfig {

    public static final String DASHBOARD_STATS_CACHE = "dashboardStats";
    public static final String BRANDS_ACTIVE_CACHE = "brandsActive";
    public static final String CATEGORIES_ROOTS_CACHE = "categoriesRoots";
    public static final String SYSTEM_SETTINGS_CACHE = "systemSettings";
    public static final String USER_DETAILS_CACHE = "userDetails";

    @Bean
    public CacheManager cacheManager(
            @Value("${app.cache.provider:caffeine}") String provider,
            ObjectProvider<RedisConnectionFactory> redisFactoryProvider,
            ObjectMapper baseObjectMapper) {
        RedisConnectionFactory redisFactory = redisFactoryProvider.getIfAvailable();
        if ("redis".equalsIgnoreCase(provider != null ? provider.trim() : "") && redisFactory != null) {
            log.info("Initializing RedisCacheManager for CRM read-through caches");
            return buildRedisCacheManager(redisFactory, baseObjectMapper);
        }
        if ("redis".equalsIgnoreCase(provider != null ? provider.trim() : "")) {
            log.warn("app.cache.provider=redis requested without RedisConnectionFactory; falling back to Caffeine");
        }
        return buildCaffeineCacheManager();
    }

    static RedisCacheManager buildRedisCacheManager(RedisConnectionFactory factory, ObjectMapper baseObjectMapper) {
        ObjectMapper cacheMapper = baseObjectMapper.copy();
        cacheMapper.registerModule(new JavaTimeModule());
        cacheMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        cacheMapper.activateDefaultTyping(
                LaissezFaireSubTypeValidator.instance,
                ObjectMapper.DefaultTyping.NON_FINAL,
                JsonTypeInfo.As.PROPERTY
        );

        RedisSerializationContext.SerializationPair<Object> valueSerializer =
                RedisSerializationContext.SerializationPair.fromSerializer(
                        new GenericJackson2JsonRedisSerializer(cacheMapper));

        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(15))
                .disableCachingNullValues()
                .serializeValuesWith(valueSerializer);

        Map<String, RedisCacheConfiguration> perCache = Map.of(
                DASHBOARD_STATS_CACHE, defaultConfig.entryTtl(Duration.ofMinutes(5)),
                BRANDS_ACTIVE_CACHE, defaultConfig.entryTtl(Duration.ofMinutes(15)),
                CATEGORIES_ROOTS_CACHE, defaultConfig.entryTtl(Duration.ofMinutes(15)),
                SYSTEM_SETTINGS_CACHE, defaultConfig.entryTtl(Duration.ofMinutes(15)),
                USER_DETAILS_CACHE, defaultConfig.entryTtl(Duration.ofSeconds(45))
        );

        return RedisCacheManager.builder(factory)
                .cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(perCache)
                .build();
    }

    static CaffeineCacheManager buildCaffeineCacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager(
                DASHBOARD_STATS_CACHE,
                BRANDS_ACTIVE_CACHE,
                CATEGORIES_ROOTS_CACHE,
                SYSTEM_SETTINGS_CACHE
        );
        manager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(500)
                .expireAfterWrite(Duration.ofMinutes(5)));
        manager.registerCustomCache(
                USER_DETAILS_CACHE,
                Caffeine.newBuilder()
                        .maximumSize(2000)
                        .expireAfterWrite(Duration.ofSeconds(45))
                        .build()
        );
        manager.setAllowNullValues(false);
        return manager;
    }
}
