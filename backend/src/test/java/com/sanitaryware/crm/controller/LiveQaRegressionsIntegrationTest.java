package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Distributor;
import com.sanitaryware.crm.entity.DistributorPayment;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.Payment;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.PurchaseOrder;
import com.sanitaryware.crm.entity.PurchaseOrderItem;
import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.CustomerRepository;
import com.sanitaryware.crm.repository.DistributorPaymentRepository;
import com.sanitaryware.crm.repository.DistributorRepository;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.PaymentRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.PurchaseOrderRepository;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("qa")
@TestPropertySource(properties = {
        "spring.jpa.open-in-view=false"
})
class LiveQaRegressionsIntegrationTest {

    @Autowired private MockMvc mockMvc;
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
    @Autowired private DistributorPaymentRepository distributorPaymentRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtTokenProvider jwtTokenProvider;

    @Test
    void healthEndpointAlwaysReturnsJsonEvenWhenBrowserRequestsXml() throws Exception {
        mockMvc.perform(get("/api/health")
                        .accept(MediaType.TEXT_HTML, MediaType.APPLICATION_XHTML_XML, MediaType.APPLICATION_XML, MediaType.ALL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"));
    }

    @Test
    void getAllPaymentsSucceedsWithOpenInViewDisabled() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        Store store = new Store();
        store.setName("QA Store " + suffix);
        store.setCode("qa-" + suffix);
        store.setIsActive(true);
        store = storeRepository.save(store);

        User admin = new User();
        admin.setStoreId(store.getId());
        admin.setUsername("qa_admin_" + suffix);
        admin.setEmail("qa_admin_" + suffix + "@example.com");
        admin.setPassword(passwordEncoder.encode("TestPass@123"));
        admin.setFullName("QA Admin");
        admin.setRole(User.UserRole.ADMIN);
        admin.setIsActive(true);
        admin = userRepository.save(admin);

        Customer customer = new Customer();
        customer.setStoreId(store.getId());
        customer.setName("QA Customer " + suffix);
        customer.setPhoneNumber("98765" + String.format("%05d", Math.abs(suffix.hashCode()) % 100000));
        customer = customerRepository.save(customer);

        Order order = new Order();
        order.setStoreId(store.getId());
        order.setOrderNumber("ORD-QA-" + suffix);
        order.setCustomer(customer);
        order.setCreatedBy(admin);
        order.setOrderDate(LocalDate.now());
        order.setStatus(Order.OrderStatus.CONFIRMED);
        order.setSubtotal(new BigDecimal("1000.00"));
        order.setTaxPercentage(new BigDecimal("18.00"));
        order.setTaxAmount(new BigDecimal("180.00"));
        order.setTotal(new BigDecimal("1180.00"));
        order.setPaidAmount(new BigDecimal("500.00"));
        order.setBalanceAmount(new BigDecimal("680.00"));
        order.setPaymentStatus(Order.PaymentStatus.PARTIAL);
        order = orderRepository.save(order);

        Payment payment = new Payment();
        payment.setStoreId(store.getId());
        payment.setOrder(order);
        payment.setReceivedBy(admin);
        payment.setPaymentNumber("PAY-QA-" + suffix);
        payment.setPaymentDate(LocalDate.now());
        payment.setAmount(new BigDecimal("500.00"));
        payment.setPaymentMethod(Payment.PaymentMethod.UPI);
        paymentRepository.save(payment);

        String token = jwtTokenProvider.generateToken(admin.getUsername(), admin.getRole().name(), admin.getStoreId());

        mockMvc.perform(get("/api/payments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].paymentNumber").value("PAY-QA-" + suffix))
                .andExpect(jsonPath("$[0].orderNumber").value("ORD-QA-" + suffix))
                .andExpect(jsonPath("$[0].customerName").value("QA Customer " + suffix))
                .andExpect(jsonPath("$[0].receivedByName").value("QA Admin"));
    }

    @Test
    void productSearchAndListExcludeInactiveProductsWhenRequested() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        Store store = new Store();
        store.setName("QA Prod Store " + suffix);
        store.setCode("qap-" + suffix);
        store.setIsActive(true);
        store = storeRepository.save(store);

        User admin = new User();
        admin.setStoreId(store.getId());
        admin.setUsername("qa_padmin_" + suffix);
        admin.setEmail("qa_padmin_" + suffix + "@example.com");
        admin.setPassword(passwordEncoder.encode("TestPass@123"));
        admin.setFullName("QA Prod Admin");
        admin.setRole(User.UserRole.ADMIN);
        admin.setIsActive(true);
        admin = userRepository.save(admin);

        Brand brand = new Brand();
        brand.setStoreId(store.getId());
        brand.setName("QA Brand " + suffix);
        brand.setIsActive(true);
        brand = brandRepository.save(brand);

        Category category = new Category();
        category.setStoreId(store.getId());
        category.setName("QA Cat " + suffix);
        category.setIsActive(true);
        category = categoryRepository.save(category);

        Product active = new Product();
        active.setStoreId(store.getId());
        active.setSku("ACT-" + suffix);
        active.setName("QA Basin Active " + suffix);
        active.setBrand(brand);
        active.setCategory(category);
        active.setMrp(new BigDecimal("1000.00"));
        active.setSellingPrice(new BigDecimal("900.00"));
        active.setStockQuantity(10);
        active.setIsActive(true);
        active.setIsAvailable(true);
        productRepository.save(active);

        Product inactive = new Product();
        inactive.setStoreId(store.getId());
        inactive.setSku("INA-" + suffix);
        inactive.setName("QA Basin Inactive " + suffix);
        inactive.setBrand(brand);
        inactive.setCategory(category);
        inactive.setMrp(new BigDecimal("1000.00"));
        inactive.setSellingPrice(new BigDecimal("900.00"));
        inactive.setStockQuantity(10);
        inactive.setIsActive(false);
        inactive.setIsAvailable(true);
        productRepository.save(inactive);

        String token = jwtTokenProvider.generateToken(admin.getUsername(), admin.getRole().name(), admin.getStoreId());

        mockMvc.perform(get("/api/products")
                        .param("isActive", "true")
                        .param("isAvailable", "true")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("ACT-" + suffix));

        mockMvc.perform(get("/api/products/search")
                        .param("query", "QA Basin")
                        .param("isActive", "true")
                        .param("isAvailable", "true")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("ACT-" + suffix));
    }

    @Test
    void purchaseOrdersAndDistributorPaymentsSucceedWithOpenInViewDisabled() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        Store store = new Store();
        store.setName("QA PO Store " + suffix);
        store.setCode("qapo-" + suffix);
        store.setIsActive(true);
        store = storeRepository.save(store);

        User admin = new User();
        admin.setStoreId(store.getId());
        admin.setUsername("qa_po_admin_" + suffix);
        admin.setEmail("qa_po_admin_" + suffix + "@example.com");
        admin.setPassword(passwordEncoder.encode("TestPass@123"));
        admin.setFullName("QA PO Admin");
        admin.setRole(User.UserRole.ADMIN);
        admin.setIsActive(true);
        admin = userRepository.save(admin);

        Brand brand = new Brand();
        brand.setStoreId(store.getId());
        brand.setName("QA PO Brand " + suffix);
        brand.setIsActive(true);
        brand = brandRepository.save(brand);

        Category category = new Category();
        category.setStoreId(store.getId());
        category.setName("QA PO Cat " + suffix);
        category.setIsActive(true);
        category = categoryRepository.save(category);

        Product product = new Product();
        product.setStoreId(store.getId());
        product.setSku("POSKU-" + suffix);
        product.setName("QA PO Product " + suffix);
        product.setBrand(brand);
        product.setCategory(category);
        product.setMrp(new BigDecimal("1000.00"));
        product.setSellingPrice(new BigDecimal("900.00"));
        product.setPurchasePrice(new BigDecimal("500.00"));
        product.setStockQuantity(20);
        product.setIsActive(true);
        product.setIsAvailable(true);
        product = productRepository.save(product);

        Distributor distributor = new Distributor();
        distributor.setStoreId(store.getId());
        distributor.setName("QA Dist " + suffix);
        distributor.setPhoneNumber("98765" + String.format("%05d", Math.abs(suffix.hashCode()) % 100000));
        distributor.setEmail("dist-" + suffix + "@example.com");
        distributor.setIsActive(true);
        distributor = distributorRepository.save(distributor);

        PurchaseOrder po = new PurchaseOrder();
        po.setStoreId(store.getId());
        po.setPoNumber("PO-QA-" + suffix);
        po.setDistributor(distributor);
        po.setOrderDate(LocalDate.now());
        po.setStatus(PurchaseOrder.POStatus.ORDERED);
        po.setSubtotal(new BigDecimal("5000.00"));
        po.setTaxPercentage(new BigDecimal("18.00"));
        po.setTaxAmount(new BigDecimal("900.00"));
        po.setTotal(new BigDecimal("5900.00"));
        po.setPaidAmount(new BigDecimal("1000.00"));
        po.setBalanceAmount(new BigDecimal("4900.00"));

        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setPurchaseOrder(po);
        item.setProduct(product);
        item.setQuantity(10);
        item.setUnitCost(new BigDecimal("500.00"));
        item.setLineTotal(new BigDecimal("5000.00"));
        po.getItems().add(item);
        po = purchaseOrderRepository.save(po);

        DistributorPayment dp = new DistributorPayment();
        dp.setStoreId(store.getId());
        dp.setDistributor(distributor);
        dp.setPurchaseOrder(po);
        dp.setPaidBy(admin);
        dp.setPaymentNumber("DPAY-QA-" + suffix);
        dp.setPaymentDate(LocalDate.now());
        dp.setAmount(new BigDecimal("1000.00"));
        dp.setPaymentMethod(DistributorPayment.PaymentMethod.UPI);
        distributorPaymentRepository.save(dp);

        String token = jwtTokenProvider.generateToken(admin.getUsername(), admin.getRole().name(), admin.getStoreId());

        mockMvc.perform(get("/api/purchase-orders")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].poNumber").value("PO-QA-" + suffix))
                .andExpect(jsonPath("$.content[0].distributorName").value("QA Dist " + suffix))
                .andExpect(jsonPath("$.content[0].items[0].productName").value("QA PO Product " + suffix));

        mockMvc.perform(get("/api/purchase-orders/" + po.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.poNumber").value("PO-QA-" + suffix))
                .andExpect(jsonPath("$.distributorName").value("QA Dist " + suffix))
                .andExpect(jsonPath("$.items[0].productName").value("QA PO Product " + suffix));

        mockMvc.perform(get("/api/purchase-orders/distributor/" + distributor.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].poNumber").value("PO-QA-" + suffix))
                .andExpect(jsonPath("$[0].distributorName").value("QA Dist " + suffix));

        mockMvc.perform(get("/api/distributor-payments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].paymentNumber").value("DPAY-QA-" + suffix))
                .andExpect(jsonPath("$.content[0].distributorName").value("QA Dist " + suffix))
                .andExpect(jsonPath("$.content[0].poNumber").value("PO-QA-" + suffix));
    }
}
