package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.dto.DashboardDTO;
import com.sanitaryware.crm.dto.OrderDTO;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.mapper.OrderMapper;
import com.sanitaryware.crm.repository.*;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    private final OrderRepository orderRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final PaymentRepository paymentRepository;
    private final DistributorPaymentRepository distributorPaymentRepository;
    private final OrderMapper orderMapper;
    private final AccessControlService accessControlService;

    public String dashboardCacheKey() {
        Long storeId = TenantContext.requireStoreId();
        var user = accessControlService.currentUser();
        if (user == null || user.getRole() == null) {
            return "store:" + storeId + ":ANON";
        }
        return user.getRole() == User.UserRole.SALES
                ? "store:" + storeId + ":" + user.getRole().name() + ":" + user.getUsername()
                : "store:" + storeId + ":" + user.getRole().name();
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, key = "#root.target.dashboardCacheKey()")
    public DashboardDTO getDashboardStats() {
        Long storeId = TenantContext.requireStoreId();
        var currentUser = accessControlService.currentUser();
        boolean warehouse = currentUser.getRole() == User.UserRole.WAREHOUSE;
        boolean isExecutive = currentUser.getRole() == User.UserRole.ADMIN || currentUser.getRole() == User.UserRole.MANAGER;
        LocalDate now = LocalDate.now();
        LocalDate startOfMonth = now.with(TemporalAdjusters.firstDayOfMonth());
        LocalDate endOfMonth = now.with(TemporalAdjusters.lastDayOfMonth());

        BigDecimal totalRevenue = (!isExecutive || warehouse) ? null
                : paymentRepository.getTotalPaymentsBetweenDatesByStoreId(storeId, startOfMonth, endOfMonth);
        if (isExecutive && !warehouse && totalRevenue == null) totalRevenue = BigDecimal.ZERO;

        long totalOrders = orderRepository.countByStoreId(storeId);
        Long totalCustomers = warehouse ? null : customerRepository.countByStoreId(storeId);
        // Preserve the dashboard's existing <10 threshold (catalogue alerts use reorderLevel).
        long lowStockProducts = productRepository.countByStoreIdAndStockQuantityLessThan(storeId, 10);
        BigDecimal distributorPaymentsTotal = (!isExecutive || warehouse) ? null : distributorPaymentRepository
                .getTotalDistributorPaymentsBetweenDatesByStoreId(storeId, startOfMonth, endOfMonth);
        BigDecimal totalReceivables = (!isExecutive || warehouse) ? null : orderRepository.getTotalBalanceByStoreId(storeId);
        BigDecimal totalPayables = (!isExecutive || warehouse) ? null : purchaseOrderRepository.getTotalBalanceByStoreId(storeId);

        var recentPage = PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt"));
        List<OrderDTO> recentOrders = null;
        if (!warehouse) {
            List<Order> recentEntities = (accessControlService.isSales(currentUser)
                    ? orderRepository.findByStoreIdAndCreatedByUsername(storeId, currentUser.getUsername(), recentPage)
                    : orderRepository.findByStoreId(storeId, recentPage)).getContent();
            Map<Long, List<com.sanitaryware.crm.entity.OrderItem>> itemsByOrderId = recentEntities.isEmpty()
                    ? Map.of()
                    : orderRepository.findItemsWithProductByOrderIds(recentEntities.stream().map(Order::getId).toList()).stream()
                            .collect(Collectors.groupingBy(item -> item.getOrder().getId()));
            recentOrders = recentEntities.stream()
                    .map(order -> orderMapper.toDTO(order, itemsByOrderId.getOrDefault(order.getId(), List.of())))
                    .collect(Collectors.toList());
        }

        // Order status breakdown across all order statuses
        Map<String, Long> orderStatusBreakdown = new HashMap<>();
        for (Order.OrderStatus status : Order.OrderStatus.values()) {
            orderStatusBreakdown.put(status.name(), 0L);
        }

        orderRepository.countByStatusAndStoreId(storeId).forEach(row ->
                orderStatusBreakdown.put(row.getStatus().name(), row.getCount()));
        long pendingOrders = orderStatusBreakdown.get(Order.OrderStatus.PENDING.name());

        // Monthly revenue for the last 6 months in a single grouped SQL query (executive only)
        Map<String, BigDecimal> monthlyRevenue = (!isExecutive || warehouse) ? null : new java.util.LinkedHashMap<>();
        if (isExecutive && !warehouse) {
            LocalDate sixMonthsStart = now.minusMonths(5).with(TemporalAdjusters.firstDayOfMonth());
            Map<String, BigDecimal> totalsByYearMonth = new HashMap<>();
            paymentRepository.getMonthlyPaymentsBetweenDatesByStoreId(storeId, sixMonthsStart, endOfMonth)
                    .forEach(row -> {
                        if (row.getYearNum() != null && row.getMonthNum() != null) {
                            totalsByYearMonth.put(row.getYearNum() + "-" + row.getMonthNum(),
                                    row.getTotal() != null ? row.getTotal() : BigDecimal.ZERO);
                        }
                    });
            for (int i = 5; i >= 0; i--) {
                LocalDate monthDate = now.minusMonths(i);
                String monthLabel = monthDate.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH);
                String ymKey = monthDate.getYear() + "-" + monthDate.getMonthValue();
                BigDecimal rev = i == 0 ? totalRevenue : totalsByYearMonth.getOrDefault(ymKey, BigDecimal.ZERO);
                monthlyRevenue.put(monthLabel, rev != null ? rev : BigDecimal.ZERO);
            }
        }

        List<DashboardDTO.ProductSalesDTO> topProducts = null;
        if (!warehouse) {
            topProducts = orderRepository
                    .findTopProductSalesByStoreId(storeId, Order.OrderStatus.CANCELLED, PageRequest.of(0, 5)).stream()
                    .map(row -> new DashboardDTO.ProductSalesDTO(
                            row.getProductName(),
                            row.getQuantitySold(),
                            isExecutive ? row.getTotalRevenue() : null))
                    .toList();
        }

        return DashboardDTO.builder()
                .totalRevenue(totalRevenue)
                .totalOrders(totalOrders)
                .pendingOrders(pendingOrders)
                .totalCustomers(totalCustomers)
                .lowStockProducts(lowStockProducts)
                .distributorPaymentsTotal(distributorPaymentsTotal)
                .totalPayables(totalPayables)
                .totalReceivables(totalReceivables)
                .recentOrders(recentOrders)
                .orderStatusBreakdown(orderStatusBreakdown)
                .monthlyRevenue(monthlyRevenue)
                .topProducts(topProducts)
                .build();
    }
}
