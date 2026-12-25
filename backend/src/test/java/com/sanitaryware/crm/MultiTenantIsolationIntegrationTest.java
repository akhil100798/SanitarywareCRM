package com.sanitaryware.crm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.entity.AuditLog;
import com.sanitaryware.crm.entity.CatalogImportJob;
import com.sanitaryware.crm.entity.CatalogVersion;
import com.sanitaryware.crm.entity.Payment;
import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.entity.SystemSettings;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.AuditLogRepository;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CatalogImportJobRepository;
import com.sanitaryware.crm.repository.CatalogVersionRepository;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.repository.SystemSettingsRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.JwtTokenProvider;
import com.sanitaryware.crm.security.TenantContext;
import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("qa")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MultiTenantIsolationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StoreRepository storeRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SystemSettingsRepository systemSettingsRepository;

    @Autowired
    private BrandRepository brandRepository;

    @Autowired
    private CatalogVersionRepository catalogVersionRepository;

    @Autowired
    private CatalogImportJobRepository catalogImportJobRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private CacheManager cacheManager;

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void superAdminProvisionedOwners_IsolateCatalogDiscountsResourcesCachesAndSuspension() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String superUsername = "tenant_root_" + suffix;
        User superAdmin = new User();
        superAdmin.setUsername(superUsername);
        superAdmin.setEmail(superUsername + "@platform.local");
        superAdmin.setPassword(passwordEncoder.encode("Password@123"));
        superAdmin.setFullName("Tenant Isolation Platform Admin");
        superAdmin.setRole(User.UserRole.SUPER_ADMIN);
        superAdmin.setIsActive(true);
        superAdmin.setTotpEnabled(false);
        userRepository.save(superAdmin);

        String superToken = login(superUsername, "Password@123").token();
        TenantOwner ownerA = provisionStore(superToken, suffix, "a");
        TenantOwner ownerB = provisionStore(superToken, suffix, "b");
        assertThat(ownerA.storeId()).isNotEqualTo(ownerB.storeId());

        TenantData storeA = seedTenantData(ownerA, "Store A", "9700000001", new BigDecimal("38.00"), 1);
        TenantData storeB = seedTenantData(ownerB, "Store B", "9700000002", new BigDecimal("25.00"), 2);

        assertThat(storeA.brandId()).isNotEqualTo(storeB.brandId());
        assertThat(storeA.productId()).isNotEqualTo(storeB.productId());
        assertThat(storeA.customerId()).isNotEqualTo(storeB.customerId());
        assertThat(storeA.discountRuleId()).isNotEqualTo(storeB.discountRuleId());
        assertThat(storeA.sharedPhone()).isEqualTo(storeB.sharedPhone());

        assertProductValues(ownerA.token(), storeA.productId(), new BigDecimal("875.00"), 17);
        assertProductValues(ownerB.token(), storeB.productId(), new BigDecimal("925.00"), 29);
        assertDiscountResolution(ownerA.token(), storeA.productId(), storeA.customerId(), new BigDecimal("38.00"));
        assertDiscountResolution(ownerB.token(), storeB.productId(), storeB.customerId(), new BigDecimal("25.00"));

        assertForeignResourceIsolation(ownerA.token(), ownerB, storeB);

        // Each cached collection and settings object must resolve from the caller's store only.
        String brandsA = getBody(ownerA.token(), "/api/brands/active");
        String brandsB = getBody(ownerB.token(), "/api/brands/active");
        assertThat(brandsA).contains("Ashirvad", storeA.exclusiveBrandName()).doesNotContain(storeB.exclusiveBrandName());
        assertThat(brandsB).contains("Ashirvad", storeB.exclusiveBrandName()).doesNotContain(storeA.exclusiveBrandName());

        String rootsA = getBody(ownerA.token(), "/api/categories/roots");
        String rootsB = getBody(ownerB.token(), "/api/categories/roots");
        assertThat(rootsA).contains("CPVC Pipes", storeA.exclusiveCategoryName()).doesNotContain(storeB.exclusiveCategoryName());
        assertThat(rootsB).contains("CPVC Pipes", storeB.exclusiveCategoryName()).doesNotContain(storeA.exclusiveCategoryName());

        JsonNode dashboardA = getJson(ownerA.token(), "/api/dashboard/stats");
        JsonNode dashboardB = getJson(ownerB.token(), "/api/dashboard/stats");
        assertThat(dashboardA.path("totalOrders").asInt()).isEqualTo(1);
        assertThat(dashboardB.path("totalOrders").asInt()).isEqualTo(2);
        assertThat(dashboardA.path("recentOrders").toString()).doesNotContain(storeB.owner().owner().getUsername());
        assertThat(dashboardB.path("recentOrders").toString()).doesNotContain(storeA.owner().owner().getUsername());

        assertThat(getJson(ownerA.token(), "/api/settings").path("companyName").asText())
                .isEqualTo(ownerA.storeName());
        assertThat(getJson(ownerB.token(), "/api/settings").path("companyName").asText())
                .isEqualTo(ownerB.storeName());

        Cache statsCache = cacheManager.getCache(CacheConfig.DASHBOARD_STATS_CACHE);
        Cache brandCache = cacheManager.getCache(CacheConfig.BRANDS_ACTIVE_CACHE);
        Cache rootsCache = cacheManager.getCache(CacheConfig.CATEGORIES_ROOTS_CACHE);
        Cache settingsCache = cacheManager.getCache(CacheConfig.SYSTEM_SETTINGS_CACHE);
        assertThat(statsCache).isNotNull();
        assertThat(brandCache).isNotNull();
        assertThat(rootsCache).isNotNull();
        assertThat(settingsCache).isNotNull();
        assertThat(statsCache.get("store:" + ownerA.storeId() + ":ADMIN")).isNotNull();
        assertThat(statsCache.get("store:" + ownerB.storeId() + ":ADMIN")).isNotNull();
        assertThat(brandCache.get("store:" + ownerA.storeId() + ":active")).isNotNull();
        assertThat(brandCache.get("store:" + ownerB.storeId() + ":active")).isNotNull();
        assertThat(rootsCache.get("store:" + ownerA.storeId() + ":roots")).isNotNull();
        assertThat(rootsCache.get("store:" + ownerB.storeId() + ":roots")).isNotNull();
        assertThat(settingsCache.get("store:" + ownerA.storeId())).isNotNull();
        assertThat(settingsCache.get("store:" + ownerB.storeId())).isNotNull();

        // Suspension is checked against the active JWT on every request, without disrupting Store A.
        mockMvc.perform(patch("/api/platform/stores/" + ownerB.storeId() + "/status")
                        .header("Authorization", "Bearer " + superToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("active", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", ownerB.owner().getUsername(), "password", "Password@123"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/brands/active").header("Authorization", "Bearer " + ownerB.token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/brands/active").header("Authorization", "Bearer " + ownerA.token()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/dashboard/stats").header("Authorization", "Bearer " + ownerA.token()))
                .andExpect(status().isOk());
    }

    private TenantOwner provisionStore(String superToken, String suffix, String label) throws Exception {
        String ownerUsername = "owner" + label + "_" + suffix;
        String storeName = "Isolation Store " + label.toUpperCase() + " " + suffix;
        String code = "ISO_" + label.toUpperCase() + "_" + suffix;
        String body = objectMapper.writeValueAsString(Map.ofEntries(
                Map.entry("code", code),
                Map.entry("name", storeName),
                Map.entry("contactEmail", ownerUsername + "@tenant.local"),
                Map.entry("contactPhone", label.equals("a") ? "9300000001" : "9300000002"),
                Map.entry("currencySymbol", "INR"),
                Map.entry("ownerUsername", ownerUsername),
                Map.entry("ownerEmail", ownerUsername + "@tenant.local"),
                Map.entry("ownerPassword", "Password@123"),
                Map.entry("ownerFullName", "Owner " + label.toUpperCase())));
        MvcResult created = mockMvc.perform(post("/api/platform/stores")
                        .header("Authorization", "Bearer " + superToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        long storeId = objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();
        LoginSession session = login(ownerUsername, "Password@123");
        User owner = userRepository.findByUsername(ownerUsername).orElseThrow();
        return new TenantOwner(storeId, storeName, owner, session.token());
    }

    private TenantData seedTenantData(TenantOwner tenant, String label, String distributorPhone,
            BigDecimal categoryDiscount, int orderCount) throws Exception {
        String token = tenant.token();
        String exclusiveBrand = label + " exclusive brand";
        String exclusiveCategory = label + " exclusive category";
        long brandId = createBrand(token, "Ashirvad");
        createBrand(token, exclusiveBrand);
        long categoryId = createCategory(token, "CPVC Pipes");
        createCategory(token, exclusiveCategory);
        JsonNode product = createPricedProduct(token, "70000247", "89" + tenant.storeId() + "001", categoryId,
                brandId, label.equals("Store A") ? new BigDecimal("875.00") : new BigDecimal("925.00"),
                label.equals("Store A") ? 17 : 29);
        long productId = product.path("id").asLong();
        long customerId = createCustomer(token, label + " shared phone customer", "9876543210");
        long distributorId = createDistributor(token, label + " distributor", distributorPhone);
        JsonNode quotation = createQuotation(token, customerId, productId,
                label.equals("Store A") ? new BigDecimal("875.00") : new BigDecimal("925.00"));
        long quotationId = quotation.path("id").asLong();
        assertAuditPersisted(tenant.storeId(), "QUOTATION", quotationId, "CREATE");
        long firstOrderId = createOrder(token, customerId, productId,
                label.equals("Store A") ? new BigDecimal("875.00") : new BigDecimal("925.00"));
        assertAuditPersisted(tenant.storeId(), "ORDER", firstOrderId, "CREATE");
        long paymentId = createPayment(token, firstOrderId, new BigDecimal("100.00"));
        assertAuditPersisted(tenant.storeId(), "PAYMENT", paymentId, "RECORD_PAYMENT");
        long purchaseOrderId = createPurchaseOrder(token, distributorId, productId);
        for (int index = 1; index < orderCount; index++) {
            createOrder(token, customerId, productId,
                    label.equals("Store A") ? new BigDecimal("875.00") : new BigDecimal("925.00"));
        }

        Map<String, Object> ruleBody = new java.util.LinkedHashMap<>();
        ruleBody.put("categoryId", categoryId);
        ruleBody.put("discountPercent", categoryDiscount);
        ruleBody.put("maxDiscountPercent", categoryDiscount.add(new BigDecimal("5.00")));
        ruleBody.put("isActive", true);
        String ruleResponse = mockMvc.perform(post("/api/discount-rules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ruleBody)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long discountRuleId = objectMapper.readTree(ruleResponse).path("id").asLong();

        return new TenantData(tenant, productId, brandId, categoryId, customerId, distributorId,
                quotationId, firstOrderId, paymentId, purchaseOrderId, discountRuleId,
                product.path("sellingPrice").decimalValue(), product.path("stockQuantity").asInt(),
                "9876543210", exclusiveBrand, exclusiveCategory);
    }

    private void assertAuditPersisted(Long storeId, String entityType, Long entityId, String action) {
        assertThat(auditLogRepository.findByStoreIdAndEntityTypeAndEntityIdOrderByCreatedAtDesc(
                storeId, entityType, entityId))
                .anySatisfy(auditLog -> assertThat(auditLog.getAction()).isEqualTo(action));
    }

    private JsonNode createPricedProduct(String token, String sku, String barcode, long categoryId, long brandId,
            BigDecimal price, int stock) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "sku", sku,
                "barcode", barcode,
                "name", "Ashirvad CPVC Pipe " + sku,
                "categoryId", categoryId,
                "brandId", brandId,
                "mrp", price.add(new BigDecimal("100.00")),
                "sellingPrice", price,
                "stockQuantity", stock));
        String response = mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    private void assertProductValues(String token, long productId, BigDecimal price, int stock) throws Exception {
        mockMvc.perform(get("/api/products/" + productId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("70000247"))
                .andExpect(jsonPath("$.sellingPrice").value(price.doubleValue()))
                .andExpect(jsonPath("$.stockQuantity").value(stock));
    }

    private void assertDiscountResolution(String token, long productId, long customerId, BigDecimal discount) throws Exception {
        mockMvc.perform(get("/api/discount-rules/resolve")
                        .header("Authorization", "Bearer " + token)
                        .param("productId", String.valueOf(productId))
                        .param("customerId", String.valueOf(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discountPercent").value(discount.doubleValue()))
                .andExpect(jsonPath("$.matchedScope").value("CATEGORY"));
    }

    private void assertForeignResourceIsolation(String token, TenantOwner ownerB, TenantData dataB) throws Exception {
        assertForeignCrudDenied(token, "/api/brands/" + dataB.brandId(), getJson(ownerB.token(), "/api/brands/" + dataB.brandId()));
        assertForeignCrudDenied(token, "/api/categories/" + dataB.categoryId(), getJson(ownerB.token(), "/api/categories/" + dataB.categoryId()));
        assertForeignCrudDenied(token, "/api/products/" + dataB.productId(), getJson(ownerB.token(), "/api/products/" + dataB.productId()));
        assertForeignCrudDenied(token, "/api/customers/" + dataB.customerId(), getJson(ownerB.token(), "/api/customers/" + dataB.customerId()));
        assertForeignCrudDenied(token, "/api/distributors/" + dataB.distributorId(), getJson(ownerB.token(), "/api/distributors/" + dataB.distributorId()));
        assertForeignCrudDenied(token, "/api/quotations/" + dataB.quotationId(), getJson(ownerB.token(), "/api/quotations/" + dataB.quotationId()));
        assertForeignCrudDenied(token, "/api/orders/" + dataB.orderId(), getJson(ownerB.token(), "/api/orders/" + dataB.orderId()));
        assertForeignCrudDenied(token, "/api/purchase-orders/" + dataB.purchaseOrderId(), getJson(ownerB.token(), "/api/purchase-orders/" + dataB.purchaseOrderId()));

        mockMvc.perform(patch("/api/products/" + dataB.productId() + "/stock")
                        .header("Authorization", "Bearer " + token).param("quantity", "1"))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/distributors/" + dataB.distributorId() + "/toggle-status")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/quotations/" + dataB.quotationId() + "/status")
                        .header("Authorization", "Bearer " + token).param("status", "ACCEPTED"))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/orders/" + dataB.orderId() + "/status")
                        .header("Authorization", "Bearer " + token).param("status", "CONFIRMED"))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/purchase-orders/" + dataB.purchaseOrderId() + "/status")
                        .header("Authorization", "Bearer " + token).param("status", "CANCELLED"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/payments/" + dataB.paymentId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/payments/" + dataB.paymentId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());

        JsonNode rule = ownerBRule(ownerB.token(), dataB.discountRuleId());
        JsonNode rulesA = getJson(token, "/api/discount-rules");
        assertThat(rulesA).noneMatch(node -> node.path("id").asLong() == dataB.discountRuleId());
        mockMvc.perform(get("/api/discount-rules/" + dataB.discountRuleId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/discount-rules/" + dataB.discountRuleId())
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(rule.toString()))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/discount-rules/" + dataB.discountRuleId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());

        // Report and audit endpoints are collection/query APIs: foreign IDs must produce no foreign rows.
        JsonNode outstanding = getJson(token, "/api/reports/customer-outstanding?customerId=" + dataB.customerId());
        assertThat(outstanding.path("customers").size()).isZero();
        JsonNode auditPage = getJson(token, "/api/audit-logs?entityType=ORDER&entityId=" + dataB.orderId());
        assertThat(auditPage.path("content")).isEmpty();
        mockMvc.perform(get("/api/audit-logs/" + dataB.orderId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/users/" + ownerB.owner().getId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/users/" + ownerB.owner().getId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/users/" + ownerB.owner().getId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/users/" + ownerB.owner().getId() + "/access")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "SALES", "active", false))))
                .andExpect(status().isNotFound());
        assertThat(getBody(token, "/api/users")).doesNotContain(ownerB.owner().getUsername());
    }

    private void assertForeignCrudDenied(String token, String path, JsonNode foreignResource) throws Exception {
        mockMvc.perform(get(path).header("Authorization", "Bearer " + token)).andExpect(status().isNotFound());
        mockMvc.perform(put(path).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(foreignResource.toString()))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(path).header("Authorization", "Bearer " + token)).andExpect(status().isNotFound());
    }

    private JsonNode ownerBRule(String token, long ruleId) throws Exception {
        JsonNode rules = getJson(token, "/api/discount-rules");
        for (JsonNode rule : rules) if (rule.path("id").asLong() == ruleId) return rule;
        throw new AssertionError("Discount rule not found in its owning store");
    }

    private JsonNode getJson(String token, String path) throws Exception {
        return objectMapper.readTree(getBody(token, path));
    }

    private String getBody(String token, String path) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private record TenantOwner(long storeId, String storeName, User owner, String token) { }

    private record TenantData(TenantOwner owner, long productId, long brandId, long categoryId, long customerId,
            long distributorId, long quotationId, long orderId, long paymentId, long purchaseOrderId,
            long discountRuleId, BigDecimal sellingPrice, int stockQuantity, String sharedPhone,
            String exclusiveBrandName, String exclusiveCategoryName) { }

    @Test
    void multiTenantCore_IsolatesAuthDataConstraintsPortalAndCachesAcrossStores() throws Exception {
        // 1. Seed Store #2, Store #2 SystemSettings, and Store #2 Admin user
        Store store2 = storeRepository.findByCode("STORE2").orElseGet(() ->
                storeRepository.save(Store.builder()
                        .code("STORE2")
                        .name("Second Sanitaryware Store")
                        .gstNumber("29STORE20001Z5")
                        .contactEmail("store2@example.com")
                        .contactPhone("9000022222")
                        .isActive(true)
                        .build()));
        Long store2Id = store2.getId();
        assertThat(store2Id).isNotEqualTo(1L);

        systemSettingsRepository.findByStoreId(store2Id).orElseGet(() -> {
            SystemSettings s2 = new SystemSettings();
            s2.setStoreId(store2Id);
            s2.setCompanyName("Second Store Sanitaryware Pvt Ltd");
            s2.setCurrencySymbol("INR");
            return systemSettingsRepository.save(s2);
        });

        String store2Username = "store2admin_" + UUID.randomUUID().toString().substring(0, 8);
        User store2Admin = new User();
        store2Admin.setUsername(store2Username);
        store2Admin.setEmail(store2Username + "@example.com");
        store2Admin.setPassword(passwordEncoder.encode("Password@123"));
        store2Admin.setFullName("Store 2 Admin");
        store2Admin.setPhoneNumber("9111122222");
        store2Admin.setStoreId(store2Id);
        store2Admin.setRole(User.UserRole.ADMIN);
        store2Admin.setIsActive(true);
        store2Admin.setTotpEnabled(false);
        userRepository.save(store2Admin);

        // 2. Verify JWT claims, /api/auth/login, /api/auth/me, and /api/auth/refresh preserve storeId & storeName
        LoginSession store1Session = login("qaadmin", "Password@123");
        assertThat(store1Session.storeId()).isEqualTo(1L);
        assertThat(jwtTokenProvider.extractStoreId(store1Session.token())).isEqualTo(1L);

        LoginSession store2Session = login(store2Username, "Password@123");
        assertThat(store2Session.storeId()).isEqualTo(store2Id);
        assertThat(store2Session.storeName()).isEqualTo("Second Sanitaryware Store");
        assertThat(jwtTokenProvider.extractStoreId(store2Session.token())).isEqualTo(store2Id);

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storeId").value(store2Id))
                .andExpect(jsonPath("$.storeName").value("Second Sanitaryware Store"));

        assertThat(store2Session.refreshCookie()).isNotNull();
        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(store2Session.refreshCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storeId").value(store2Id))
                .andExpect(jsonPath("$.storeName").value("Second Sanitaryware Store"));

        // 3. Create Store #1 domain graph (brand, category, product, customer, distributor, quotation, order, PO, payment, catalog version/job)
        String sharedBrandName = "TenantIsoBrand-" + UUID.randomUUID().toString().substring(0, 6);
        String sharedCatName = "TenantIsoCat-" + UUID.randomUUID().toString().substring(0, 6);
        String sharedSku = "ISO-SKU-" + UUID.randomUUID().toString().substring(0, 6);
        String sharedBarcode = "899" + System.nanoTime() % 1_000_000_000L;
        String sharedPhone = "98" + String.format("%08d", Math.abs(sharedSku.hashCode()) % 100_000_000);

        long s1BrandId = createBrand(store1Session.token(), sharedBrandName);
        long s1CatId = createCategory(store1Session.token(), sharedCatName);
        long s1ProdId = createProduct(store1Session.token(), sharedSku, sharedBarcode, s1CatId, s1BrandId);
        long s1CustId = createCustomer(store1Session.token(), "Store1 Customer", sharedPhone);
        long s1DistId = createDistributor(store1Session.token(), "Store1 Distributor", "9700011111");

        JsonNode s1Quote = createQuotation(store1Session.token(), s1CustId, s1ProdId, new BigDecimal("500.00"));
        long s1QuoteId = s1Quote.get("id").asLong();

        long s1OrderId = createOrder(store1Session.token(), s1CustId, s1ProdId, new BigDecimal("500.00"));
        long s1PaymentId = createPayment(store1Session.token(), s1OrderId, new BigDecimal("100.00"));
        long s1PoId = createPurchaseOrder(store1Session.token(), s1DistId, s1ProdId);

        CatalogVersion s1CatalogVersion = catalogVersionRepository.save(CatalogVersion.builder()
                .storeId(1L)
                .brand(brandRepository.findByIdAndStoreId(s1BrandId, 1L).orElseThrow())
                .versionTag("v1-store1")
                .fileName("store1.pdf")
                .sha256("a".repeat(64))
                .totalProducts(1)
                .createdCount(1)
                .updatedCount(0)
                .status("ACTIVE")
                .createdAt(LocalDateTime.now())
                .createdBy("qaadmin")
                .build());

        String s1JobId = "job-s1-" + UUID.randomUUID().toString().substring(0, 8);
        CatalogImportJob s1Job = new CatalogImportJob();
        s1Job.setJobId(s1JobId);
        s1Job.setStoreId(1L);
        s1Job.setJobType("PREVIEW");
        s1Job.setBrandId(s1BrandId);
        s1Job.setBrandName(sharedBrandName);
        s1Job.setFileName("store1.pdf");
        s1Job.setStatus("COMPLETED");
        s1Job.setCurrentPage(1);
        s1Job.setTotalPages(1);
        s1Job.setProgressPercent(100);
        s1Job.setStageMessage("Done");
        s1Job.setProductsFound(1);
        s1Job.setImagesCropped(0);
        s1Job.setCreatedAt(LocalDateTime.now());
        s1Job.setUpdatedAt(LocalDateTime.now());
        catalogImportJobRepository.save(s1Job);

        // 4. Composite unique indexes: Store #2 can create identical brand name, category name, SKU, barcode, and customer phone!
        long s2BrandId = createBrand(store2Session.token(), sharedBrandName);
        long s2CatId = createCategory(store2Session.token(), sharedCatName);
        // Also try spoofing "storeId": 1 inside POST body -> must be ignored and saved under Store #2
        long s2ProdId = createProductWithSpoofedStoreId(store2Session.token(), sharedSku, sharedBarcode, s2CatId, s2BrandId);
        long s2CustId = createCustomer(store2Session.token(), "Store2 Customer", sharedPhone);
        long s2DistId = createDistributor(store2Session.token(), "Store2 Distributor", "9700011111");
        JsonNode s2Quote = createQuotation(store2Session.token(), s2CustId, s2ProdId, new BigDecimal("750.00"));
        String s2ShareToken = s2Quote.get("shareToken").asText();
        createOrder(store2Session.token(), s2CustId, s2ProdId, new BigDecimal("750.00"));

        assertThat(s2BrandId).isNotEqualTo(s1BrandId);
        assertThat(s2ProdId).isNotEqualTo(s1ProdId);
        assertThat(s2CustId).isNotEqualTo(s1CustId);

        // 5. Cross-tenant isolation + spoofed X-Store-Id / ?storeId=1 bypass attempts: Store #2 gets 404 on all Store #1 IDs
        mockMvc.perform(get("/api/products/" + s1ProdId)
                        .header("Authorization", "Bearer " + store2Session.token())
                        .header("X-Store-Id", "1")
                        .queryParam("storeId", "1"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/products/" + s1ProdId)
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/customers/" + s1CustId)
                        .header("Authorization", "Bearer " + store2Session.token())
                        .header("X-Store-Id", "1"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/distributors/" + s1DistId)
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/quotations/" + s1QuoteId)
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/orders/" + s1OrderId)
                        .header("Authorization", "Bearer " + store2Session.token())
                        .queryParam("storeId", "1"))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/orders/" + s1OrderId + "/status")
                        .header("Authorization", "Bearer " + store2Session.token())
                        .param("status", "CONFIRMED"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/purchase-orders/" + s1PoId)
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/payments/" + s1PaymentId)
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/catalog-versions/" + s1CatalogVersion.getId() + "/circular")
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/catalog-versions/" + s1CatalogVersion.getId() + "/rollback")
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products/catalog-jobs/" + s1JobId)
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isNotFound());

        // Store #2 list endpoints never leak Store #1 IDs (such as s1DistId)
        String s2DistList = mockMvc.perform(get("/api/distributors")
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(s2DistList).contains("Store2 Distributor");
        assertThat(s2DistList).doesNotContain("Store1 Distributor");

        // 6. Customer portal resolves Store #2 branding for PDF & writes audit under Store #2 on accept
        byte[] portalPdfBytes = mockMvc.perform(get("/api/portal/quotations/" + s2ShareToken + "/pdf"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var doc = Loader.loadPDF(portalPdfBytes)) {
            String pdfText = new PDFTextStripper().getText(doc);
            assertThat(pdfText).contains("Second Store Sanitaryware Pvt Ltd");
        }

        mockMvc.perform(post("/api/portal/quotations/" + s2ShareToken + "/accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        List<AuditLog> acceptLogs = auditLogRepository.findAll().stream()
                .filter(log -> "PORTAL_ACCEPT".equals(log.getAction())
                        && Long.valueOf(s2Quote.get("id").asLong()).equals(log.getEntityId()))
                .toList();
        assertThat(acceptLogs).isNotEmpty();
        assertThat(acceptLogs).allMatch(log -> store2Id.equals(log.getStoreId()));

        // 7. Tenant-scoped caches: Store #1 and Store #2 have separate cache entries and Store #2 writes do not evict Store #1
        mockMvc.perform(get("/api/dashboard/stats")
                        .header("Authorization", "Bearer " + store1Session.token()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/dashboard/stats")
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isOk());

        Cache statsCache = cacheManager.getCache(CacheConfig.DASHBOARD_STATS_CACHE);
        assertThat(statsCache).isNotNull();
        String s1CacheKey = "store:1:ADMIN";
        String s2CacheKey = "store:" + store2Id + ":ADMIN";
        assertThat(statsCache.get(s1CacheKey)).isNotNull();
        assertThat(statsCache.get(s2CacheKey)).isNotNull();

        // Mutate Store #2 customer -> evicts Store #2's dashboardStats, must NOT evict Store #1's dashboardStats
        createCustomer(store2Session.token(), "Store2 Extra Customer", "9800099999");
        assertThat(statsCache.get(s1CacheKey)).isNotNull();
        await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
                assertThat(statsCache.get(s2CacheKey)).isNull());

        // Settings cache must stay store-scoped
        mockMvc.perform(get("/api/settings")
                        .header("Authorization", "Bearer " + store2Session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value("Second Store Sanitaryware Pvt Ltd"));
        mockMvc.perform(get("/api/settings")
                        .header("Authorization", "Bearer " + store1Session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value(org.hamcrest.Matchers.not("Second Store Sanitaryware Pvt Ltd")));
    }

    private LoginSession login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        Cookie refreshCookie = result.getResponse().getCookie("crm_refresh_token");
        return new LoginSession(
                json.get("token").asText(),
                json.path("storeId").asLong(),
                json.path("storeName").asText(null),
                refreshCookie);
    }

    private long createBrand(String token, String name) throws Exception {
        String response = mockMvc.perform(post("/api/brands")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name, "isActive", true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private long createCategory(String token, String name) throws Exception {
        String response = mockMvc.perform(post("/api/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name, "isActive", true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private long createProduct(String token, String sku, String barcode, long catId, long brandId) throws Exception {
        Map<String, Object> body = Map.of(
                "sku", sku,
                "barcode", barcode,
                "name", "Ceramic Basin " + sku,
                "categoryId", catId,
                "brandId", brandId,
                "mrp", new BigDecimal("1000.00"),
                "sellingPrice", new BigDecimal("900.00"),
                "stockQuantity", 20);
        String response = mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private long createProductWithSpoofedStoreId(String token, String sku, String barcode, long catId, long brandId) throws Exception {
        Map<String, Object> body = Map.of(
                "storeId", 1L,
                "sku", sku,
                "barcode", barcode,
                "name", "Ceramic Basin Store2 " + sku,
                "categoryId", catId,
                "brandId", brandId,
                "mrp", new BigDecimal("1200.00"),
                "sellingPrice", new BigDecimal("1000.00"),
                "stockQuantity", 20);
        String response = mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Store-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private long createCustomer(String token, String name, String phone) throws Exception {
        String response = mockMvc.perform(post("/api/customers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name, "phoneNumber", phone))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private long createDistributor(String token, String name, String phone) throws Exception {
        String response = mockMvc.perform(post("/api/distributors")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name, "phoneNumber", phone))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private JsonNode createQuotation(String token, long customerId, long productId, BigDecimal price) throws Exception {
        Map<String, Object> body = Map.of(
                "customerId", customerId,
                "validUntil", LocalDate.now().plusDays(14).toString(),
                "items", List.of(Map.of(
                        "productId", productId,
                        "quantity", 1,
                        "unitPrice", price)));
        String response = mockMvc.perform(post("/api/quotations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    private long createOrder(String token, long customerId, long productId, BigDecimal price) throws Exception {
        Map<String, Object> body = Map.of(
                "customerId", customerId,
                "items", List.of(Map.of(
                        "productId", productId,
                        "quantity", 1,
                        "unitPrice", price)));
        String response = mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private long createPayment(String token, long orderId, BigDecimal amount) throws Exception {
        Map<String, Object> body = Map.of(
                "orderId", orderId,
                "amount", amount,
                "paymentMethod", Payment.PaymentMethod.CASH.name());
        String response = mockMvc.perform(post("/api/payments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private long createPurchaseOrder(String token, long distributorId, long productId) throws Exception {
        Map<String, Object> body = Map.of(
                "distributorId", distributorId,
                "items", List.of(Map.of(
                        "productId", productId,
                        "quantity", 2,
                        "unitCost", new BigDecimal("250.00"))));
        String response = mockMvc.perform(post("/api/purchase-orders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private record LoginSession(String token, long storeId, String storeName, Cookie refreshCookie) {
    }
}
