package com.sanitaryware.crm.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.dto.DistributorPaymentDTO;
import com.sanitaryware.crm.dto.OrderDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Distributor;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.CustomerRepository;
import com.sanitaryware.crm.repository.DistributorPaymentRepository;
import com.sanitaryware.crm.repository.DistributorRepository;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.TenantUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("qa")
class IdempotencyIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private BrandRepository brandRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private DistributorRepository distributorRepository;
    @Autowired private DistributorPaymentRepository distributorPaymentRepository;

    private String adminUsername;
    private TenantUserDetails adminPrincipal;
    private Product savedProduct;
    private Customer savedCustomer;
    private Distributor savedDistributor;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        adminUsername = "idem_admin_" + suffix;
        User admin = new User();
        admin.setStoreId(1L);
        admin.setUsername(adminUsername);
        admin.setPassword("$2a$10$dummyhashedpasswordvalue1234567890123456789012345678");
        admin.setEmail(adminUsername + "@store.local");
        admin.setFullName("Idem Admin");
        admin.setRole(User.UserRole.ADMIN);
        admin.setIsActive(true);
        userRepository.save(admin);
        adminPrincipal = new TenantUserDetails(adminUsername, "unused", true, true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")), 1L);

        Brand brand = new Brand();
        brand.setStoreId(1L);
        brand.setName("Brand-" + suffix);
        brand.setIsActive(true);
        brand = brandRepository.save(brand);

        Category category = new Category();
        category.setStoreId(1L);
        category.setName("Cat-" + suffix);
        category.setIsActive(true);
        category = categoryRepository.save(category);

        Product product = new Product();
        product.setStoreId(1L);
        product.setSku("SKU-" + suffix);
        product.setName("Wall Hung WC " + suffix);
        product.setBrand(brand);
        product.setCategory(category);
        product.setMrp(new BigDecimal("10000.00"));
        product.setSellingPrice(new BigDecimal("8000.00"));
        product.setStockQuantity(20);
        product.setIsAvailable(true);
        savedProduct = productRepository.save(product);

        Customer customer = new Customer();
        customer.setStoreId(1L);
        customer.setName("Customer " + suffix);
        customer.setPhoneNumber("98" + String.valueOf(10000000 + Math.abs(suffix.hashCode() % 89999999)));
        customer.setCustomerType(Customer.CustomerType.RETAIL);
        savedCustomer = customerRepository.save(customer);

        Distributor distributor = new Distributor();
        distributor.setStoreId(1L);
        distributor.setName("Distributor " + suffix);
        distributor.setPhoneNumber("97" + String.valueOf(10000000 + Math.abs(suffix.hashCode() % 89999999)));
        distributor.setOutstandingBalance(new BigDecimal("5000.00"));
        savedDistributor = distributorRepository.save(distributor);
    }

    @Test
    void postOrdersReplaysSameIdempotencyKeyWithoutDoubleStockDeductionAndRejectsMismatch() throws Exception {
        long initialOrderCount = orderRepository.count();
        String key = "ord-idem-" + UUID.randomUUID();

        OrderDTO.OrderItemDTO item = new OrderDTO.OrderItemDTO();
        item.setProductId(savedProduct.getId());
        item.setQuantity(3);
        item.setUnitPrice(new BigDecimal("8000.00"));

        OrderDTO payload = new OrderDTO();
        payload.setCustomerId(savedCustomer.getId());
        payload.setOrderDate(LocalDate.now());
        payload.setStatus("CONFIRMED");
        payload.setTaxPercentage(new BigDecimal("18.00"));
        payload.setItems(List.of(item));

        MvcResult first = mockMvc.perform(post("/api/orders")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminPrincipal))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode firstJson = objectMapper.readTree(first.getResponse().getContentAsString());
        assertEquals(initialOrderCount + 1, orderRepository.count());
        assertEquals(17, productRepository.findById(savedProduct.getId()).orElseThrow().getStockQuantity());

        // Exact retry with same Idempotency-Key returns identical order without deducting stock twice
        MvcResult replay = mockMvc.perform(post("/api/orders")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminPrincipal))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode replayJson = objectMapper.readTree(replay.getResponse().getContentAsString());
        assertEquals(firstJson.get("id").asLong(), replayJson.get("id").asLong());
        assertEquals(firstJson.get("orderNumber").asText(), replayJson.get("orderNumber").asText());
        assertEquals(initialOrderCount + 1, orderRepository.count());
        assertEquals(17, productRepository.findById(savedProduct.getId()).orElseThrow().getStockQuantity());

        // Reusing key with mutated payload returns 409 Conflict
        payload.getItems().get(0).setQuantity(5);
        mockMvc.perform(post("/api/orders")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminPrincipal))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isConflict());
    }

    @Test
    void postDistributorPaymentsReplaysSameIdempotencyKeyAndRejectsMismatch() throws Exception {
        long initialPaymentCount = distributorPaymentRepository.count();
        String key = "dist-pay-idem-" + UUID.randomUUID();

        DistributorPaymentDTO payload = new DistributorPaymentDTO();
        payload.setDistributorId(savedDistributor.getId());
        payload.setAmount(new BigDecimal("1200.00"));
        payload.setPaymentMethod("BANK_TRANSFER");
        payload.setPaymentDate(LocalDate.now());
        payload.setNotes("Supplier advance");

        MvcResult first = mockMvc.perform(post("/api/distributor-payments")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminPrincipal))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode firstJson = objectMapper.readTree(first.getResponse().getContentAsString());
        assertEquals(initialPaymentCount + 1, distributorPaymentRepository.count());
        assertEquals(0, new BigDecimal("3800.00").compareTo(
                distributorRepository.findById(savedDistributor.getId()).orElseThrow().getOutstandingBalance()));

        MvcResult replay = mockMvc.perform(post("/api/distributor-payments")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminPrincipal))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode replayJson = objectMapper.readTree(replay.getResponse().getContentAsString());
        assertEquals(firstJson.get("id").asLong(), replayJson.get("id").asLong());
        assertEquals(firstJson.get("paymentNumber").asText(), replayJson.get("paymentNumber").asText());
        assertEquals(initialPaymentCount + 1, distributorPaymentRepository.count());
        assertEquals(0, new BigDecimal("3800.00").compareTo(
                distributorRepository.findById(savedDistributor.getId()).orElseThrow().getOutstandingBalance()));

        // Reusing key with mutated amount triggers 409 Conflict
        payload.setAmount(new BigDecimal("1500.00"));
        mockMvc.perform(post("/api/distributor-payments")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminPrincipal))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isConflict());
    }
}
