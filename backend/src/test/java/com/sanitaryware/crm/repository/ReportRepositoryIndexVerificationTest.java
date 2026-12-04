package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.dto.ReportDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.OrderItem;
import com.sanitaryware.crm.entity.Payment;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.security.TenantContext;
import com.sanitaryware.crm.service.ReportService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("qa")
@Transactional
class ReportRepositoryIndexVerificationTest {

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private OrderRepository orderRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private BrandRepository brandRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private ReportService reportService;

    @Test
    void performanceAndMigrationIndexesExistForHeavyReportQueries() {
        List<String> indexNames = jdbcTemplate.queryForList(
                        "SELECT DISTINCT INDEX_NAME FROM INFORMATION_SCHEMA.INDEXES WHERE TABLE_SCHEMA = 'PUBLIC'",
                        String.class
                ).stream()
                .map(String::toUpperCase)
                .collect(Collectors.toList());

        Set<String> expectedIndexes = Set.of(
                "IDX_ORDERS_ORDER_DATE_STATUS",
                "IDX_ORDER_ITEMS_PRODUCT_ORDER",
                "IDX_PAYMENTS_ORDER_DATE",
                "IDX_QUOTATIONS_CUSTOMER_STATUS",
                "IDX_PURCHASE_ORDERS_ORDER_DATE_STATUS",
                "IDX_CATALOG_JOBS_STATUS_UPDATED",
                "IDX_NDL_EXT_MSG"
        );

        for (String expected : expectedIndexes) {
            assertTrue(indexNames.contains(expected),
                    "Expected Flyway-managed index missing from schema: " + expected);
        }

        // Verify EXPLAIN plans succeed cleanly for gst-summary, sales-summary, and payment-aging filters
        String salesExplain = jdbcTemplate.queryForObject(
                "EXPLAIN SELECT id, total, tax_amount FROM orders WHERE order_date BETWEEN ? AND ? AND status <> 'CANCELLED'",
                String.class,
                LocalDate.now().minusDays(30),
                LocalDate.now()
        );
        assertNotNull(salesExplain);

        String agingExplain = jdbcTemplate.queryForObject(
                "EXPLAIN SELECT p.order_id, SUM(p.amount) FROM payments p WHERE p.payment_date BETWEEN ? AND ? GROUP BY p.order_id",
                String.class,
                LocalDate.now().minusDays(90),
                LocalDate.now()
        );
        assertNotNull(agingExplain);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void heavyReportQueriesAndIndexedRepositoriesReturnAccurateAggregates() {
        TenantContext.setStoreId(1L);
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        User user = new User();
        user.setStoreId(1L);
        user.setUsername("rep_" + suffix);
        user.setPassword("$2a$10$dummyhashedpasswordvalue1234567890123456789012345678");
        user.setEmail("rep_" + suffix + "@store.local");
        user.setFullName("Report Tester");
        user.setRole(User.UserRole.ADMIN);
        user.setIsActive(true);
        user = userRepository.save(user);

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
        product.setSku("SKU-REP-" + suffix);
        product.setName("Ceramic Basin " + suffix);
        product.setHsnCode("6910");
        product.setGstRate(new BigDecimal("18.00"));
        product.setBrand(brand);
        product.setCategory(category);
        product.setMrp(new BigDecimal("2000.00"));
        product.setSellingPrice(new BigDecimal("1000.00"));
        product.setStockQuantity(50);
        product.setIsAvailable(true);
        product = productRepository.save(product);

        Customer customer = new Customer();
        customer.setStoreId(1L);
        customer.setName("Aging Customer " + suffix);
        customer.setPhoneNumber("96" + String.valueOf(10000000 + Math.abs(suffix.hashCode() % 89999999)));
        customer.setCustomerType(Customer.CustomerType.CONTRACTOR);
        customer.setGstNumber("29ABCDE1234F1Z5");
        customer = customerRepository.save(customer);

        LocalDate today = LocalDate.now();
        Order recentOrder = new Order();
        recentOrder.setStoreId(1L);
        recentOrder.setOrderNumber("ORD-REP-" + suffix);
        recentOrder.setCustomer(customer);
        recentOrder.setCreatedBy(user);
        recentOrder.setOrderDate(today.minusDays(5));
        recentOrder.setStatus(Order.OrderStatus.CONFIRMED);
        recentOrder.setPaymentStatus(Order.PaymentStatus.PARTIAL);
        recentOrder.setTaxPercentage(new BigDecimal("18.00"));

        OrderItem item = new OrderItem();
        item.setOrder(recentOrder);
        item.setProduct(product);
        item.setQuantity(2);
        item.setUnitPrice(new BigDecimal("1000.00"));
        item.setHsnCode("6910");
        item.setGstRate(new BigDecimal("18.00"));
        item.calculateLineTotal();
        recentOrder.setItems(List.of(item));
        recentOrder.calculateTotal(); // subtotal=2000, tax=360, total=2360
        recentOrder.setPaidAmount(new BigDecimal("1000.00"));
        recentOrder.calculateBalance();
        recentOrder = orderRepository.saveAndFlush(recentOrder);

        Payment payment = new Payment();
        payment.setStoreId(1L);
        payment.setPaymentNumber("REC-REP-" + suffix);
        payment.setOrder(recentOrder);
        payment.setReceivedBy(user);
        payment.setAmount(new BigDecimal("1000.00"));
        payment.setPaymentMethod(Payment.PaymentMethod.UPI);
        payment.setPaymentDate(today.minusDays(4));
        paymentRepository.saveAndFlush(payment);

        // Repository date-bounded fetch (idx_orders_order_date_status)
        List<Order> repoOrders = orderRepository.findReportOrdersBetweenDates(today.minusDays(10), today);
        assertTrue(repoOrders.stream().anyMatch(o -> o.getOrderNumber().equals("ORD-REP-" + suffix)));

        List<Order> agingOrders = orderRepository.findNonCancelledOrdersForAging(Order.OrderStatus.CANCELLED);
        assertTrue(agingOrders.stream().anyMatch(o -> o.getOrderNumber().equals("ORD-REP-" + suffix)));

        BigDecimal totalPaidWindow = paymentRepository.getTotalPaymentsBetweenDates(today.minusDays(10), today);
        assertNotNull(totalPaidWindow);
        assertTrue(totalPaidWindow.compareTo(new BigDecimal("1000.00")) >= 0);

        // Service reports
        ReportDTO.SalesSummaryReport sales = reportService.getSalesSummary(today.minusDays(10), today, customer.getId(), null);
        assertEquals(1, sales.getTotalOrders());
        assertEquals(0, new BigDecimal("2360.00").compareTo(sales.getTotalSales()));

        ReportDTO.GstTaxSummaryReport gst = reportService.getGstTaxSummary(today.minusDays(10), today);
        assertTrue(gst.getTotalInvoices() >= 1);
        assertTrue(gst.getHsnBreakdowns().stream().anyMatch(h -> "6910".equals(h.getHsnCode())));

        Long customerId = customer.getId();
        ReportDTO.PaymentAgingReport aging = reportService.getPaymentAgingReport("CONTRACTOR");
        assertTrue(aging.getItems().stream().anyMatch(i ->
                customerId.equals(i.getCustomerId())
                        && i.getTotalOutstanding().compareTo(new BigDecimal("1360.00")) == 0
        ));
    }
}
