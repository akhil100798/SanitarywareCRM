package com.sanitaryware.crm.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.dto.BrandDTO;
import com.sanitaryware.crm.dto.CategoryDTO;
import com.sanitaryware.crm.dto.CustomerDTO;
import com.sanitaryware.crm.dto.DashboardDTO;
import com.sanitaryware.crm.dto.SystemSettingsDTO;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.TenantContext;
import com.sanitaryware.crm.service.BrandService;
import com.sanitaryware.crm.service.CategoryService;
import com.sanitaryware.crm.service.CustomerService;
import com.sanitaryware.crm.service.DashboardService;
import com.sanitaryware.crm.service.SystemSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;
import java.time.Duration;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@SpringBootTest
@ActiveProfiles("qa")
class CacheResilienceIntegrationTest {

    @Autowired private CacheManager cacheManager;
    @Autowired private BrandService brandService;
    @Autowired private CategoryService categoryService;
    @Autowired private SystemSettingsService systemSettingsService;
    @Autowired private DashboardService dashboardService;
    @Autowired private CustomerService customerService;
    @Autowired private UserRepository userRepository;
    @Autowired private ObjectMapper objectMapper;

    private String adminUser;
    private String salesUser;

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(1L);
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        adminUser = "cache_admin_" + suffix;
        salesUser = "cache_sales_" + suffix;

        saveUser(adminUser, User.UserRole.ADMIN);
        saveUser(salesUser, User.UserRole.SALES);

        for (String name : List.of(
                CacheConfig.DASHBOARD_STATS_CACHE,
                CacheConfig.BRANDS_ACTIVE_CACHE,
                CacheConfig.CATEGORIES_ROOTS_CACHE,
                CacheConfig.SYSTEM_SETTINGS_CACHE)) {
            Cache c = cacheManager.getCache(name);
            if (c != null) c.clear();
        }
    }

    @AfterEach
    void clearSecurity() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    private void saveUser(String username, User.UserRole role) {
        User user = new User();
        user.setStoreId(1L);
        user.setUsername(username);
        user.setPassword("$2a$10$dummyhashedpasswordvalue1234567890123456789012345678");
        user.setEmail(username + "@store.local");
        user.setFullName(username);
        user.setRole(role);
        user.setIsActive(true);
        userRepository.save(user);
    }

    private void authenticateAs(String username, String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        username, "unused", List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    void fallsBackToCaffeineAndSupportsRedisCacheManagerConfiguration() {
        assertInstanceOf(CaffeineCacheManager.class, cacheManager);

        RedisConnectionFactory mockFactory = mock(RedisConnectionFactory.class);
        RedisCacheManager redisCacheManager = CacheConfig.buildRedisCacheManager(mockFactory, objectMapper);
        redisCacheManager.afterPropertiesSet();
        assertNotNull(redisCacheManager);
        assertTrue(redisCacheManager.getCacheConfigurations().containsKey(CacheConfig.DASHBOARD_STATS_CACHE));
        assertTrue(redisCacheManager.getCacheConfigurations().containsKey(CacheConfig.BRANDS_ACTIVE_CACHE));
        assertTrue(redisCacheManager.getCacheConfigurations().containsKey(CacheConfig.CATEGORIES_ROOTS_CACHE));
        assertTrue(redisCacheManager.getCacheConfigurations().containsKey(CacheConfig.SYSTEM_SETTINGS_CACHE));
    }

    @Test
    void cachesReadEndpointsAndStrictlyEvictsOnWrite() {
        authenticateAs(adminUser, "ADMIN");

        // 1. Active Brands cache + eviction
        List<BrandDTO> brands1 = brandService.getActiveBrands();
        assertNotNull(cacheManager.getCache(CacheConfig.BRANDS_ACTIVE_CACHE).get("store:1:active"));
        BrandDTO newBrand = new BrandDTO();
        newBrand.setName("CacheBrand-" + UUID.randomUUID().toString().substring(0, 6));
        newBrand.setIsActive(true);
        brandService.createBrand(newBrand);
        await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                assertNull(cacheManager.getCache(CacheConfig.BRANDS_ACTIVE_CACHE).get("store:1:active"),
                        "Brand write must evict active brands cache"));
        List<BrandDTO> brands2 = brandService.getActiveBrands();
        assertTrue(brands2.size() >= brands1.size() + 1);

        // 2. Root Categories cache + eviction
        List<CategoryDTO> roots1 = categoryService.getRootCategories();
        assertNotNull(cacheManager.getCache(CacheConfig.CATEGORIES_ROOTS_CACHE).get("store:1:roots"));
        CategoryDTO newCat = new CategoryDTO();
        newCat.setName("CacheRootCat-" + UUID.randomUUID().toString().substring(0, 6));
        newCat.setIsActive(true);
        categoryService.createCategory(newCat);
        await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                assertNull(cacheManager.getCache(CacheConfig.CATEGORIES_ROOTS_CACHE).get("store:1:roots"),
                        "Category write must evict root categories cache"));
        List<CategoryDTO> roots2 = categoryService.getRootCategories();
        assertTrue(roots2.size() >= roots1.size() + 1);

        // 3. System Settings cache + eviction
        SystemSettingsDTO settings1 = systemSettingsService.getSettings();
        assertNotNull(cacheManager.getCache(CacheConfig.SYSTEM_SETTINGS_CACHE).get("store:1"));
        SystemSettingsDTO update = SystemSettingsDTO.builder()
                .companyName("Cache Test Store")
                .currencySymbol(settings1.getCurrencySymbol() != null ? settings1.getCurrencySymbol() : "₹")
                .build();
        systemSettingsService.updateSettings(update);
        await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                assertNull(cacheManager.getCache(CacheConfig.SYSTEM_SETTINGS_CACHE).get("store:1"),
                        "Settings write must evict systemSettings cache"));
        assertEquals("Cache Test Store", systemSettingsService.getSettings().getCompanyName());

        // 4. Dashboard stats cache with RBAC role isolation + write eviction
        DashboardDTO adminStats = dashboardService.getDashboardStats();
        assertNotNull(adminStats.getTotalRevenue(), "ADMIN dashboard stats include executive revenue");
        assertNotNull(cacheManager.getCache(CacheConfig.DASHBOARD_STATS_CACHE).get("store:1:ADMIN"));

        authenticateAs(salesUser, "SALES");
        DashboardDTO salesStats = dashboardService.getDashboardStats();
        assertNull(salesStats.getTotalRevenue(), "SALES user must never receive cached ADMIN executive revenue");
        assertNotNull(cacheManager.getCache(CacheConfig.DASHBOARD_STATS_CACHE).get("store:1:SALES:" + salesUser));

        authenticateAs(adminUser, "ADMIN");
        CustomerDTO cust = new CustomerDTO();
        cust.setName("Cache Cust");
        cust.setPhoneNumber("95" + String.valueOf(10000000 + Math.abs(UUID.randomUUID().hashCode() % 89999999)));
        cust.setCustomerType(Customer.CustomerType.RETAIL);
        customerService.createCustomer(cust);
        await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                assertNull(cacheManager.getCache(CacheConfig.DASHBOARD_STATS_CACHE).get("store:1:ADMIN"),
                        "Customer write must evict dashboardStats cache after commit"));
    }
}
