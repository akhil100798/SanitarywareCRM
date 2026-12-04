package com.sanitaryware.crm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.entity.SystemSettings;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.SystemSettingsRepository;
import com.sanitaryware.crm.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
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
class PlatformStoreOnboardingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SystemSettingsRepository systemSettingsRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void platformStoreLifecycle_RbacSuspendedBlockingAndStoreScopedUserManagement() throws Exception {
        String superUsername = "superadmin_" + UUID.randomUUID().toString().substring(0, 6);
        User superAdmin = new User();
        superAdmin.setUsername(superUsername);
        superAdmin.setEmail(superUsername + "@platform.local");
        superAdmin.setPassword(passwordEncoder.encode("Password@123"));
        superAdmin.setFullName("Platform Super Admin");
        superAdmin.setRole(User.UserRole.SUPER_ADMIN);
        superAdmin.setStoreId(null);
        superAdmin.setIsActive(true);
        superAdmin.setTotpEnabled(false);
        userRepository.save(superAdmin);

        LoginSession superSession = login(superUsername, "Password@123");
        assertThat(superSession.role()).isEqualTo("SUPER_ADMIN");
        assertThat(superSession.hasStoreId()).isFalse();

        LoginSession store1Admin = login("qaadmin", "Password@123");
        LoginSession store1Manager = login("qamanager", "Password@123");
        LoginSession store1Sales = login("qasales", "Password@123");

        // 1. Store users (even Store ADMIN) cannot access /api/platform/stores/** -> 403
        for (LoginSession nonSuper : new LoginSession[]{store1Admin, store1Manager, store1Sales}) {
            mockMvc.perform(get("/api/platform/stores")
                            .header("Authorization", "Bearer " + nonSuper.token()))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/platform/stores")
                            .header("Authorization", "Bearer " + nonSuper.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "code", "UNAUTH",
                                    "name", "Blocked Store",
                                    "ownerUsername", "blockedowner",
                                    "ownerEmail", "blocked@example.com",
                                    "ownerPassword", "Password@123",
                                    "ownerFullName", "Blocked Owner"))))
                    .andExpect(status().isForbidden());
        }

        // 2. SUPER_ADMIN atomically creates store + SystemSettings + initial ADMIN owner
        String storeCode = "BLR_" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        String owner1Username = "blr_owner1_" + UUID.randomUUID().toString().substring(0, 5);
        MvcResult createStoreRes = mockMvc.perform(post("/api/platform/stores")
                        .header("Authorization", "Bearer " + superSession.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.ofEntries(
                                Map.entry("code", storeCode.toLowerCase()),
                                Map.entry("name", "Bengaluru Sanitaryware Hub"),
                                Map.entry("gstNumber", "29ABCDE1234F1Z5"),
                                Map.entry("contactEmail", "blr@sanitary.local"),
                                Map.entry("contactPhone", "9800011223"),
                                Map.entry("currencySymbol", "INR"),
                                Map.entry("ownerUsername", owner1Username),
                                Map.entry("ownerEmail", owner1Username + "@sanitary.local"),
                                Map.entry("ownerPassword", "Password@123"),
                                Map.entry("ownerFullName", "Bengaluru Owner")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(storeCode))
                .andExpect(jsonPath("$.name").value("Bengaluru Sanitaryware Hub"))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.userCount").value(1))
                .andExpect(jsonPath("$.productCount").value(0))
                .andExpect(jsonPath("$.orderCount").value(0))
                .andReturn();

        long newStoreId = objectMapper.readTree(createStoreRes.getResponse().getContentAsString()).get("id").asLong();
        SystemSettings provisionedSettings = systemSettingsRepository.findByStoreId(newStoreId).orElseThrow();
        assertThat(provisionedSettings.getCompanyName()).isEqualTo("Bengaluru Sanitaryware Hub");
        assertThat(provisionedSettings.getCurrencySymbol()).isEqualTo("INR");

        // Owner logs in and gets scoped storeId + storeName
        LoginSession owner1Session = login(owner1Username, "Password@123");
        assertThat(owner1Session.storeId()).isEqualTo(newStoreId);
        assertThat(owner1Session.storeName()).isEqualTo("Bengaluru Sanitaryware Hub");

        // 3. SUPER_ADMIN updates store metadata and adds a second owner
        mockMvc.perform(put("/api/platform/stores/" + newStoreId)
                        .header("Authorization", "Bearer " + superSession.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Bengaluru Flagship Bathware",
                                "gstNumber", "29ABCDE1234F1Z5",
                                "contactEmail", "flagship@sanitary.local",
                                "contactPhone", "9800011224"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Bengaluru Flagship Bathware"));

        String owner2Username = "blr_owner2_" + UUID.randomUUID().toString().substring(0, 5);
        mockMvc.perform(post("/api/platform/stores/" + newStoreId + "/owners")
                        .header("Authorization", "Bearer " + superSession.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", owner2Username,
                                "email", owner2Username + "@sanitary.local",
                                "password", "Password@123",
                                "fullName", "Co-Owner"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.username").value(owner2Username));

        // 4. GET /api/platform/stores reports accurate user/product/order counts
        mockMvc.perform(get("/api/platform/stores")
                        .header("Authorization", "Bearer " + superSession.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + newStoreId + ")].userCount").value(2));

        // 5. Store-scoped User Management & SUPER_ADMIN assignment restriction
        String s2ManagerUsername = "blr_mgr_" + UUID.randomUUID().toString().substring(0, 5);
        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + owner1Session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", s2ManagerUsername,
                                "email", s2ManagerUsername + "@sanitary.local",
                                "password", "Password@123",
                                "fullName", "Store 2 Manager",
                                "role", "MANAGER"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("MANAGER"));

        // Store ADMIN cannot assign SUPER_ADMIN
        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + owner1Session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "escalate_super",
                                "email", "escalate@sanitary.local",
                                "password", "Password@123",
                                "fullName", "Escalated User",
                                "role", "SUPER_ADMIN"))))
                .andExpect(status().isForbidden());

        // Store 2 MANAGER can create SALES within Store 2, cannot create ADMIN/SUPER_ADMIN
        LoginSession s2ManagerSession = login(s2ManagerUsername, "Password@123");
        String s2SalesUsername = "blr_sales_" + UUID.randomUUID().toString().substring(0, 5);
        MvcResult createdSalesRes = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + s2ManagerSession.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", s2SalesUsername,
                                "email", s2SalesUsername + "@sanitary.local",
                                "password", "Password@123",
                                "fullName", "Store 2 Sales",
                                "role", "SALES"))))
                .andExpect(status().isCreated())
                .andReturn();
        long s2SalesId = objectMapper.readTree(createdSalesRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + s2ManagerSession.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "mgr_try_admin",
                                "email", "mgr_try_admin@sanitary.local",
                                "password", "Password@123",
                                "fullName", "Blocked Admin",
                                "role", "ADMIN"))))
                .andExpect(status().isForbidden());

        // Store 1 ADMIN cannot view or update Store 2 users -> list excludes Store 2 & PATCH returns 404
        String store1UsersBody = mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + store1Admin.token()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(store1UsersBody).doesNotContain(s2SalesUsername);
        assertThat(store1UsersBody).doesNotContain(owner1Username);

        mockMvc.perform(patch("/api/users/" + s2SalesId + "/access")
                        .header("Authorization", "Bearer " + store1Admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "WAREHOUSE", "active", true))))
                .andExpect(status().isNotFound());

        // SUPER_ADMIN cannot call store-scoped /api/users
        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + superSession.token()))
                .andExpect(status().isForbidden());

        // 6. Suspending store blocks login (403), refresh (403), and active bearer token calls (403)
        mockMvc.perform(patch("/api/platform/stores/" + newStoreId + "/status")
                        .header("Authorization", "Bearer " + superSession.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("active", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", owner1Username,
                                "password", "Password@123"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Store account is suspended"));

        // Wrong password still returns 401 rather than leaking store status
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", owner1Username,
                                "password", "WrongPassword!"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(owner1Session.refreshCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Store account is suspended"));

        mockMvc.perform(get("/api/products")
                        .header("Authorization", "Bearer " + owner1Session.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Store account is suspended"));

        // Reactivating store restores login cleanly
        mockMvc.perform(patch("/api/platform/stores/" + newStoreId + "/status")
                        .header("Authorization", "Bearer " + superSession.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("active", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true));

        LoginSession reactivatedSession = login(owner1Username, "Password@123");
        assertThat(reactivatedSession.storeId()).isEqualTo(newStoreId);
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
        boolean hasStoreId = json.hasNonNull("storeId");
        return new LoginSession(
                json.get("token").asText(),
                json.get("role").asText(),
                hasStoreId,
                hasStoreId ? json.get("storeId").asLong() : null,
                json.path("storeName").asText(null),
                refreshCookie);
    }

    private record LoginSession(String token, String role, boolean hasStoreId, Long storeId, String storeName, Cookie refreshCookie) {
    }
}
