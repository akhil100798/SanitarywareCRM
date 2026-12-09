package com.sanitaryware.crm.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.entity.Payment;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.JwtTokenProvider;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("qa")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class OrderReturnIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StoreRepository storeRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Test
    void partialPaymentPartialReturnRestoresStockAndAdjustsBilling() throws Exception {
        Store store = storeRepository.findById(1L).orElseThrow();
        User admin = createUser(store, User.UserRole.ADMIN);
        User sales = createUser(store, User.UserRole.SALES);
        User warehouse = createUser(store, User.UserRole.WAREHOUSE);
        String adminToken = jwtTokenProvider.generateToken(admin.getUsername(), "ADMIN");
        String salesToken = jwtTokenProvider.generateToken(sales.getUsername(), "SALES");
        String warehouseToken = jwtTokenProvider.generateToken(warehouse.getUsername(), "WAREHOUSE");

        long brandId = createBrand(adminToken, "ReturnBrand-" + shortId());
        long categoryId = createCategory(adminToken, "ReturnCat-" + shortId());
        long productId = createProduct(adminToken, brandId, categoryId, 20, new BigDecimal("1000.00"));
        String phone = String.format("98%08d", Math.floorMod(System.nanoTime(), 100_000_000L));
        long customerId = createCustomer(salesToken, "Return Cust " + shortId(), phone);

        // Create CONFIRMED order for 4 units @ 1000 + 18% GST = 4720.00 -> stock 20 -> 16
        Map<String, Object> orderBody = Map.of(
                "customerId", customerId,
                "orderDate", LocalDate.now().toString(),
                "status", "CONFIRMED",
                "taxPercentage", new BigDecimal("18.00"),
                "items", List.of(Map.of(
                        "productId", productId,
                        "quantity", 4,
                        "unitPrice", new BigDecimal("1000.00")
                ))
        );
        String orderJson = mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + salesToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(orderBody)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4720.00))
                .andExpect(jsonPath("$.paymentStatus").value("UNPAID"))
                .andReturn().getResponse().getContentAsString();
        JsonNode orderNode = objectMapper.readTree(orderJson);
        long orderId = orderNode.get("id").asLong();
        long orderItemId = orderNode.get("items").get(0).get("id").asLong();

        Product afterOrder = productRepository.findById(productId).orElseThrow();
        assertThat(afterOrder.getStockQuantity()).isEqualTo(16);

        // Partial payment of 1500.00 at billing -> PARTIAL, balance 3220.00
        mockMvc.perform(post("/api/payments")
                        .header("Authorization", "Bearer " + salesToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "orderId", orderId,
                                "paymentDate", LocalDate.now().toString(),
                                "amount", new BigDecimal("1500.00"),
                                "paymentMethod", Payment.PaymentMethod.UPI.name()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId));

        mockMvc.perform(get("/api/orders/" + orderId)
                        .header("Authorization", "Bearer " + salesToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.paidAmount").value(1500.00))
                .andExpect(jsonPath("$.balanceAmount").value(3220.00));

        // WAREHOUSE cannot process customer return refunds (403)
        mockMvc.perform(post("/api/orders/" + orderId + "/returns")
                        .header("Authorization", "Bearer " + warehouseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "items", List.of(Map.of("orderItemId", orderItemId, "quantity", 1))
                        ))))
                .andExpect(status().isForbidden());

        // Customer returns 1 unit -> stock 16 -> 17, total 4720 -> 3540, paid stays 1500, balance 2040, PARTIAL
        mockMvc.perform(post("/api/orders/" + orderId + "/returns")
                        .header("Authorization", "Bearer " + salesToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Wrong fixture size",
                                "items", List.of(Map.of("orderItemId", orderItemId, "quantity", 1))
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.returnedTotal").value(1180.00))
                .andExpect(jsonPath("$.refundAmount").value(0.00))
                .andExpect(jsonPath("$.adjustedOrderTotal").value(3540.00))
                .andExpect(jsonPath("$.adjustedPaidAmount").value(1500.00))
                .andExpect(jsonPath("$.adjustedBalanceAmount").value(2040.00))
                .andExpect(jsonPath("$.adjustedPaymentStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.restocked").value(true));

        assertThat(productRepository.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(17);

        // Pay remaining 2040.00 -> order becomes PAID
        mockMvc.perform(post("/api/payments")
                        .header("Authorization", "Bearer " + salesToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "orderId", orderId,
                                "paymentDate", LocalDate.now().toString(),
                                "amount", new BigDecimal("2040.00"),
                                "paymentMethod", Payment.PaymentMethod.CASH.name()
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/orders/" + orderId)
                        .header("Authorization", "Bearer " + salesToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.paidAmount").value(3540.00))
                .andExpect(jsonPath("$.balanceAmount").value(0.00));

        // Return 2 more units from the now-PAID order -> overpaid by 2360.00 -> triggers UPI refund of 2360.00
        mockMvc.perform(post("/api/orders/" + orderId + "/returns")
                        .header("Authorization", "Bearer " + salesToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Customer reduced site quantity",
                                "refundMethod", "UPI",
                                "items", List.of(Map.of("orderItemId", orderItemId, "quantity", 2))
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.returnedTotal").value(2360.00))
                .andExpect(jsonPath("$.refundAmount").value(2360.00))
                .andExpect(jsonPath("$.refundMethod").value("UPI"))
                .andExpect(jsonPath("$.adjustedOrderTotal").value(1180.00))
                .andExpect(jsonPath("$.adjustedPaidAmount").value(1180.00))
                .andExpect(jsonPath("$.adjustedBalanceAmount").value(0.00))
                .andExpect(jsonPath("$.adjustedPaymentStatus").value("PAID"));

        assertThat(productRepository.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(19);

        // Cannot delete a payment exceeding remaining net paid (2040 > 1180 net paid because refund already deducted)
        String paymentsJson = mockMvc.perform(get("/api/payments/order/" + orderId)
                        .header("Authorization", "Bearer " + salesToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long largePaymentId = objectMapper.readTree(paymentsJson).get(1).get("id").asLong();
        mockMvc.perform(delete("/api/payments/" + largePaymentId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());

        // Invoice PDF includes returned quantity and refund adjustments
        byte[] pdfBytes = mockMvc.perform(get("/api/orders/" + orderId + "/invoice/pdf")
                        .header("Authorization", "Bearer " + salesToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("Returned Qty: 3");
            assertThat(text).contains("Refunded to Customer:");
        }

        // Return the last remaining 1 unit -> order transitions to REFUNDED with 0 balance & full stock 20
        mockMvc.perform(post("/api/orders/" + orderId + "/returns")
                        .header("Authorization", "Bearer " + salesToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Final return",
                                "refundMethod", "CASH",
                                "items", List.of(Map.of("orderItemId", orderItemId, "quantity", 1))
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adjustedOrderTotal").value(0.00))
                .andExpect(jsonPath("$.adjustedPaidAmount").value(0.00))
                .andExpect(jsonPath("$.adjustedPaymentStatus").value("REFUNDED"));

        assertThat(productRepository.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(20);

        mockMvc.perform(get("/api/orders/" + orderId + "/returns")
                        .header("Authorization", "Bearer " + salesToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    private String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private User createUser(Store store, User.UserRole role) {
        User u = new User();
        u.setStoreId(store.getId());
        u.setUsername("ret-" + role.name().toLowerCase() + "-" + shortId());
        u.setEmail(u.getUsername() + "@test.local");
        u.setFullName("Return Test " + role.name());
        u.setRole(role);
        u.setIsActive(true);
        u.setPassword(passwordEncoder.encode("Secret#123"));
        return userRepository.saveAndFlush(u);
    }

    private long createBrand(String token, String name) throws Exception {
        String res = mockMvc.perform(post("/api/brands")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name, "isActive", true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(res).get("id").asLong();
    }

    private long createCategory(String token, String name) throws Exception {
        String res = mockMvc.perform(post("/api/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name, "isActive", true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(res).get("id").asLong();
    }

    private long createProduct(String token, long brandId, long categoryId, int stock, BigDecimal price) throws Exception {
        String res = mockMvc.perform(post("/api/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "sku", "RET-SKU-" + shortId(),
                                "name", "Returnable Closet " + shortId(),
                                "brandId", brandId,
                                "categoryId", categoryId,
                                "mrp", price,
                                "sellingPrice", price,
                                "stockQuantity", stock
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(res).get("id").asLong();
    }

    private long createCustomer(String token, String name, String phone) throws Exception {
        String res = mockMvc.perform(post("/api/customers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name, "phoneNumber", phone))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(res).get("id").asLong();
    }
}
