package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Distributor;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.OrderItem;
import com.sanitaryware.crm.entity.Payment;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.PurchaseOrder;
import com.sanitaryware.crm.entity.PurchaseOrderItem;
import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.CustomerRepository;
import com.sanitaryware.crm.repository.DistributorRepository;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.PaymentRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.PurchaseOrderRepository;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.JwtTokenProvider;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("qa")
@TestPropertySource(properties = {
        "spring.jpa.open-in-view=false",
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
class QueryCountPerformanceTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private StoreRepository storeRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private BrandRepository brandRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private DistributorRepository distributorRepository;
    @Autowired private PurchaseOrderRepository purchaseOrderRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtTokenProvider jwtTokenProvider;

    @Test
    void hotEndpointsExecuteInConstantQueryCount() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        Store store = new Store();
        store.setName("Perf Store " + suffix);
        store.setCode("perf-" + suffix);
        store.setIsActive(true);
        store = storeRepository.save(store);

        User admin = new User();
        admin.setStoreId(store.getId());
        admin.setUsername("perf_admin_" + suffix);
        admin.setEmail("perf_admin_" + suffix + "@example.com");
        admin.setPassword(passwordEncoder.encode("StrongPass@123"));
        admin.setFullName("Perf Admin");
        admin.setRole(User.UserRole.ADMIN);
        admin.setIsActive(true);
        admin = userRepository.save(admin);

        Brand brand = new Brand();
        brand.setStoreId(store.getId());
        brand.setName("PerfBrand " + suffix);
        brand.setIsActive(true);
        brand = brandRepository.save(brand);

        Category category = new Category();
        category.setStoreId(store.getId());
        category.setName("PerfCat " + suffix);
        category.setIsActive(true);
        category = categoryRepository.save(category);

        Product product = new Product();
        product.setStoreId(store.getId());
        product.setBrand(brand);
        product.setCategory(category);
        product.setName("Perf Basin " + suffix);
        product.setSku("PERF-SKU-" + suffix);
        product.setMrp(new BigDecimal("1500.00"));
        product.setSellingPrice(new BigDecimal("1000.00"));
        product.setPurchasePrice(new BigDecimal("600.00"));
        product.setGstRate(new BigDecimal("18.00"));
        product.setStockQuantity(100);
        product.setIsActive(true);
        product.setIsAvailable(true);
        product = productRepository.save(product);

        Distributor dist = new Distributor();
        dist.setStoreId(store.getId());
        dist.setName("Perf Dist " + suffix);
        dist.setPhoneNumber("9876543210");
        dist.setIsActive(true);
        dist = distributorRepository.save(dist);

        // Seed 5 customers, 5 orders (with items), 5 payments, and 5 purchase orders (with items)
        for (int i = 0; i < 5; i++) {
            Customer customer = new Customer();
            customer.setStoreId(store.getId());
            customer.setName("Perf Customer " + i + " " + suffix);
            customer.setPhoneNumber("98765432" + i + "0");
            customer.setCustomerType(Customer.CustomerType.RETAIL);
            customer.setIsActive(true);
            customer = customerRepository.save(customer);

            Order order = new Order();
            order.setStoreId(store.getId());
            order.setOrderNumber("ORD-PERF-" + i + "-" + suffix);
            order.setCustomer(customer);
            order.setCreatedBy(admin);
            order.setOrderDate(LocalDate.now());
            order.setStatus(Order.OrderStatus.CONFIRMED);
            order.setSubtotal(new BigDecimal("1000.00"));
            order.setTaxPercentage(new BigDecimal("18.00"));
            order.setTaxAmount(new BigDecimal("180.00"));
            order.setDiscount(BigDecimal.ZERO);
            order.setShippingCharge(BigDecimal.ZERO);
            order.setTotal(new BigDecimal("1180.00"));
            order.setPaidAmount(new BigDecimal("500.00"));
            order.setBalanceAmount(new BigDecimal("680.00"));

            OrderItem item = new OrderItem();
            item.setOrder(order);
            item.setProduct(product);
            item.setQuantity(1);
            item.setUnitPrice(new BigDecimal("1000.00"));
            item.setDiscountPercentage(BigDecimal.ZERO);
            item.setLineTotal(new BigDecimal("1000.00"));
            item.setGstRate(new BigDecimal("18.00"));
            order.setItems(List.of(item));
            order = orderRepository.save(order);

            Payment payment = new Payment();
            payment.setStoreId(store.getId());
            payment.setOrder(order);
            payment.setPaymentNumber("PAY-PERF-" + i + "-" + suffix);
            payment.setPaymentDate(LocalDate.now().minusMonths(i % 4));
            payment.setAmount(new BigDecimal("500.00"));
            payment.setPaymentMethod(Payment.PaymentMethod.UPI);
            payment.setReceivedBy(admin);
            paymentRepository.save(payment);

            PurchaseOrder po = new PurchaseOrder();
            po.setStoreId(store.getId());
            po.setPoNumber("PO-PERF-" + i + "-" + suffix);
            po.setDistributor(dist);
            po.setOrderDate(LocalDate.now());
            po.setStatus(PurchaseOrder.POStatus.ORDERED);
            po.setSubtotal(new BigDecimal("600.00"));
            po.setTaxPercentage(new BigDecimal("18.00"));
            po.setTaxAmount(new BigDecimal("108.00"));
            po.setTotal(new BigDecimal("708.00"));
            po.setPaidAmount(BigDecimal.ZERO);
            po.setBalanceAmount(new BigDecimal("708.00"));

            PurchaseOrderItem poItem = new PurchaseOrderItem();
            poItem.setPurchaseOrder(po);
            poItem.setProduct(product);
            poItem.setQuantity(1);
            poItem.setReceivedQuantity(0);
            poItem.setUnitCost(new BigDecimal("600.00"));
            poItem.setLineTotal(new BigDecimal("600.00"));
            po.setItems(List.of(poItem));
            purchaseOrderRepository.save(po);
        }

        String token = jwtTokenProvider.generateToken(admin.getUsername(), admin.getRole().name(), store.getId());
        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        // 1. GET /api/payments — O(1): should NOT issue N+1 queries for 5 payments
        stats.clear();
        mockMvc.perform(get("/api/payments").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
        long paymentQueries = stats.getPrepareStatementCount();
        long orderQueries;
        long poQueries;
        long dashboardQueries;

        // 2. GET /api/orders — O(1): page + batch items (NOT N+1 per order/item)
        stats.clear();
        mockMvc.perform(get("/api/orders?size=20").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5));
        orderQueries = stats.getPrepareStatementCount();

        // 3. GET /api/purchase-orders — O(1): page + batch items
        stats.clear();
        mockMvc.perform(get("/api/purchase-orders?size=20").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5));
        poQueries = stats.getPrepareStatementCount();

        // 4. GET /api/dashboard/stats — single grouped monthly query + batch recent order items
        stats.clear();
        mockMvc.perform(get("/api/dashboard/stats").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOrders").value(5));
        dashboardQueries = stats.getPrepareStatementCount();

        System.out.println("PERF_QUERY_COUNTS payments=" + paymentQueries
                + " orders=" + orderQueries
                + " purchaseOrders=" + poQueries
                + " dashboardStats=" + dashboardQueries);

        assertTrue(paymentQueries <= 5,
                "Expected <= 5 SQL statements for GET /api/payments (O(1) incl. auth filters), got " + paymentQueries);
        assertTrue(orderQueries <= 7,
                "Expected <= 7 SQL statements for GET /api/orders (O(1) incl. auth filters), got " + orderQueries);
        assertTrue(poQueries <= 7,
                "Expected <= 7 SQL statements for GET /api/purchase-orders (O(1) incl. auth filters), got " + poQueries);
        assertTrue(dashboardQueries <= 18,
                "Expected <= 18 SQL statements for GET /api/dashboard/stats (O(1) incl. auth filters, 0 business queries on cache hit), got " + dashboardQueries);
    }
}
