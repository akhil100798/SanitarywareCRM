package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.DashboardDTO;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.mapper.OrderMapper;
import com.sanitaryware.crm.repository.*;
import com.sanitaryware.crm.security.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceImplTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private DistributorPaymentRepository distributorPaymentRepository;

    @Mock
    private OrderMapper orderMapper;

    @Mock
    private AccessControlService accessControlService;

    @InjectMocks
    private DashboardServiceImpl dashboardService;

    @BeforeEach
    void setTenant() {
        TenantContext.setStoreId(1L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void salesDashboardNeverQueriesOtherUsersRecentOrders() {
        var sales = new com.sanitaryware.crm.entity.User();
        sales.setUsername("sales-a");
        when(accessControlService.currentUser()).thenReturn(sales);
        when(accessControlService.isSales(sales)).thenReturn(true);
        when(orderRepository.findByStoreIdAndCreatedByUsername(eq(1L), eq("sales-a"), any()))
                .thenReturn(new PageImpl<>(List.of()));

        assertTrue(dashboardService.getDashboardStats().getRecentOrders().isEmpty());
        org.mockito.Mockito.verify(orderRepository, org.mockito.Mockito.never()).findByStoreId(eq(1L), any(PageRequest.class));
    }

    @Test
    void getDashboardStats_UsesAggregatesAndPreservesEmptyStatusBuckets() {
        var admin = new User();
        admin.setRole(User.UserRole.ADMIN);
        when(accessControlService.currentUser()).thenReturn(admin);
        when(paymentRepository.getTotalPaymentsBetweenDatesByStoreId(eq(1L), any(), any())).thenReturn(BigDecimal.valueOf(50000));
        when(orderRepository.countByStoreId(1L)).thenReturn(10L);
        when(orderRepository.countByStatusAndStoreId(1L)).thenReturn(Collections.emptyList());
        when(customerRepository.countByStoreId(1L)).thenReturn(25L);
        when(productRepository.countByStoreIdAndStockQuantityLessThan(1L, 10)).thenReturn(1L);
        when(distributorPaymentRepository.getTotalDistributorPaymentsBetweenDatesByStoreId(eq(1L), any(), any())).thenReturn(BigDecimal.ZERO);
        when(orderRepository.getTotalBalanceByStoreId(1L)).thenReturn(BigDecimal.valueOf(125));
        when(orderRepository.findTopProductSalesByStoreId(eq(1L), eq(Order.OrderStatus.CANCELLED), any())).thenReturn(List.of());
        when(purchaseOrderRepository.getTotalBalanceByStoreId(1L)).thenReturn(BigDecimal.valueOf(75));
        when(orderRepository.findByStoreId(eq(1L), any(PageRequest.class))).thenReturn(new PageImpl<>(Collections.emptyList()));

        DashboardDTO stats = dashboardService.getDashboardStats();

        assertNotNull(stats);
        assertEquals(BigDecimal.valueOf(50000), stats.getTotalRevenue());
        assertEquals(10L, stats.getTotalOrders());
        assertEquals(25L, stats.getTotalCustomers());
        assertEquals(1L, stats.getLowStockProducts());
        assertEquals(BigDecimal.valueOf(125), stats.getTotalReceivables());
        assertEquals(BigDecimal.valueOf(75), stats.getTotalPayables());
        assertEquals(0L, stats.getPendingOrders());
        assertEquals(Order.OrderStatus.values().length, stats.getOrderStatusBreakdown().size());
        org.mockito.Mockito.verify(orderRepository, org.mockito.Mockito.never()).findAll();
        org.mockito.Mockito.verify(productRepository, org.mockito.Mockito.never()).findAll();
        assertNotNull(stats.getMonthlyRevenue());
        assertEquals(6, stats.getMonthlyRevenue().size());
        assertNotNull(stats.getTopProducts());
    }

    @Test
    void warehouseDashboardOmitsCustomerFinanceAndOrderDetails() throws Exception {
        var warehouse = new User();
        warehouse.setRole(User.UserRole.WAREHOUSE);
        when(accessControlService.currentUser()).thenReturn(warehouse);
        when(orderRepository.countByStoreId(1L)).thenReturn(7L);
        when(orderRepository.countByStatusAndStoreId(1L)).thenReturn(Collections.emptyList());
        when(productRepository.countByStoreIdAndStockQuantityLessThan(1L, 10)).thenReturn(2L);

        DashboardDTO stats = dashboardService.getDashboardStats();

        assertEquals(7L, stats.getTotalOrders());
        assertEquals(2L, stats.getLowStockProducts());
        assertEquals(0L, stats.getPendingOrders());
        assertNull(stats.getTotalCustomers());
        assertNull(stats.getTotalRevenue());
        assertNull(stats.getDistributorPaymentsTotal());
        assertNull(stats.getTotalReceivables());
        assertNull(stats.getTotalPayables());
        assertNull(stats.getRecentOrders());
        assertNull(stats.getTopProducts());
        assertNull(stats.getMonthlyRevenue());

        String json = new ObjectMapper().writeValueAsString(stats);
        for (String sensitiveField : List.of("totalCustomers", "totalRevenue", "distributorPaymentsTotal",
                "totalReceivables", "totalPayables", "monthlyRevenue", "recentOrders", "topProducts")) {
            assertFalse(json.contains("\"" + sensitiveField + "\""), sensitiveField + " must not be serialized");
        }
        org.mockito.Mockito.verifyNoInteractions(paymentRepository, distributorPaymentRepository, purchaseOrderRepository);
        org.mockito.Mockito.verify(orderRepository, org.mockito.Mockito.never()).getTotalBalanceByStoreId(any());
        org.mockito.Mockito.verify(orderRepository, org.mockito.Mockito.never()).findByStoreId(any(), any(PageRequest.class));
        org.mockito.Mockito.verify(orderRepository, org.mockito.Mockito.never()).findTopProductSalesByStoreId(any(), any(), any());
        org.mockito.Mockito.verifyNoInteractions(orderMapper);
        org.mockito.Mockito.verify(customerRepository, org.mockito.Mockito.never()).countByStoreId(any());
    }
}
