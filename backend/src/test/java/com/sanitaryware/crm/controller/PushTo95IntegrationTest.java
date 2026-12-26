package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Distributor;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.Quotation;
import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.CustomerRepository;
import com.sanitaryware.crm.repository.DistributorRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.QuotationRepository;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("qa")
class PushTo95IntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private StoreRepository storeRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private BrandRepository brandRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private DistributorRepository distributorRepository;
    @Autowired private QuotationRepository quotationRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtTokenProvider jwtTokenProvider;

    @Test
    void crossTenantBackToBackPoReturns404EvenWithEmptyBodyAndLikeWildcardsAreEscaped() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        Store storeA = storeRepository.save(Store.builder()
                .name("Store A " + suffix).code("sa-" + suffix).isActive(true).build());
        Store storeB = storeRepository.save(Store.builder()
                .name("Store B " + suffix).code("sb-" + suffix).isActive(true).build());

        User adminA = new User();
        adminA.setStoreId(storeA.getId());
        adminA.setUsername("adminA_" + suffix);
        adminA.setEmail("a_" + suffix + "@example.com");
        adminA.setPassword(passwordEncoder.encode("StrongPass@123"));
        adminA.setFullName("Admin A");
        adminA.setRole(User.UserRole.ADMIN);
        adminA.setIsActive(true);
        adminA = userRepository.save(adminA);

        User adminB = new User();
        adminB.setStoreId(storeB.getId());
        adminB.setUsername("adminB_" + suffix);
        adminB.setEmail("b_" + suffix + "@example.com");
        adminB.setPassword(passwordEncoder.encode("StrongPass@123"));
        adminB.setFullName("Admin B");
        adminB.setRole(User.UserRole.ADMIN);
        adminB.setIsActive(true);
        adminB = userRepository.save(adminB);

        Customer customerA = new Customer();
        customerA.setStoreId(storeA.getId());
        customerA.setName("Alpha Sanitary " + suffix);
        customerA.setPhoneNumber("9990001111");
        customerA.setCustomerType(Customer.CustomerType.RETAIL);
        customerA.setIsActive(true);
        customerA = customerRepository.save(customerA);

        Brand brandA = new Brand();
        brandA.setStoreId(storeA.getId());
        brandA.setName("BrandA " + suffix);
        brandA.setIsActive(true);
        brandA = brandRepository.save(brandA);

        Category catA = new Category();
        catA.setStoreId(storeA.getId());
        catA.setName("CatA " + suffix);
        catA.setIsActive(true);
        catA = categoryRepository.save(catA);

        Product prodA = new Product();
        prodA.setStoreId(storeA.getId());
        prodA.setBrand(brandA);
        prodA.setCategory(catA);
        prodA.setName("Alpha Basin " + suffix);
        prodA.setSku("SKU-A-" + suffix);
        prodA.setMrp(new BigDecimal("1000.00"));
        prodA.setSellingPrice(new BigDecimal("900.00"));
        prodA.setStockQuantity(10);
        prodA.setIsActive(true);
        prodA.setIsAvailable(true);
        productRepository.save(prodA);

        Distributor distA = new Distributor();
        distA.setStoreId(storeA.getId());
        distA.setName("Alpha Distributor " + suffix);
        distA.setPhoneNumber("8880001111");
        distA.setIsActive(true);
        distributorRepository.save(distA);

        Quotation quoteA = new Quotation();
        quoteA.setStoreId(storeA.getId());
        quoteA.setQuotationNumber("QTN-A-" + suffix);
        quoteA.setCustomer(customerA);
        quoteA.setCreatedBy(adminA);
        quoteA.setQuotationDate(LocalDate.now());
        quoteA.setValidUntil(LocalDate.now().plusDays(7));
        quoteA.setStatus(Quotation.QuotationStatus.DRAFT);
        quoteA.setSubtotal(BigDecimal.ZERO);
        quoteA.setTaxPercentage(BigDecimal.ZERO);
        quoteA.setTaxAmount(BigDecimal.ZERO);
        quoteA.setDiscount(BigDecimal.ZERO);
        quoteA.setTotal(BigDecimal.ZERO);
        quoteA = quotationRepository.save(quoteA);

        String tokenA = jwtTokenProvider.generateToken(adminA.getUsername(), adminA.getRole().name(), storeA.getId());
        String tokenB = jwtTokenProvider.generateToken(adminB.getUsername(), adminB.getRole().name(), storeB.getId());

        // 1. Cross-tenant generate-purchase-orders with empty body returns 404 (not 400 or 200)
        mockMvc.perform(post("/api/quotations/" + quoteA.getId() + "/generate-purchase-orders")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());

        // 2. LIKE wildcards return 0 false matches across search endpoints
        mockMvc.perform(get("/api/customers/search").param("query", "%")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/customers/search").param("query", "_")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/products/search").param("query", "%")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/products/search").param("query", "_")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/distributors").param("search", "%")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/distributors").param("search", "_")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }
}
