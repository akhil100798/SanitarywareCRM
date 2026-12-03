package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.dto.DashboardDTO;
import com.sanitaryware.crm.dto.OrderDTO;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.mapper.OrderMapper;
import com.sanitaryware.crm.repository.*;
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
        var user = accessControlService.currentUser();
        if (user == null || user.getRole() == null) {
            return "ANON";
        }
        return user.getRole() == User.UserRole.SALES
                ? user.getRole().name() + ":" + user.getUsername()
                : user.getRole().name();
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, key = "#root.target.dashboardCacheKey()")
    public DashboardDTO getDashboardStats() {
        var currentUser = accessControlService.currentUser();
        boolean warehouse = currentUser.getRole() == User.UserRole.WAREHOUSE;
        boolean isExecutive = currentUser.getRole() == User.UserRole.ADMIN || currentUser.getRole() == User.UserRole.MANAGER;
        LocalDate now = LocalDate.now();
        LocalDate startOfMonth = now.with(TemporalAdjusters.firstDayOfMonth());
        LocalDate endOfMonth = now.with(TemporalAdjusters.lastDayOfMonth());

        BigDecimal totalRevenue = (!isExecutive || warehouse) ? null
                : paymentRepository.getTotalPaymentsBetweenDates(startOfMonth, endOfMonth);
        if (isExecutive && !warehouse && totalRevenue == null) totalRevenue = BigDecimal.ZERO;

        long totalOrders = orderRepository.count();
        Long totalCustomers = warehouse ? null : customerRepository.count();
        // Preserve the dashboard's existing <10 threshold (catalogue alerts use reorderLevel).
        long lowStockProducts = productRepository.countByStockQuantityLessThan(10);
        BigDecimal distributorPaymentsTotal = (!isExecutive || warehouse) ? null : distributorPaymentRepository
                .getTotalDistributorPaymentsBetweenDates(startOfMonth, endOfMonth);
        BigDecimal totalReceivables = (!isExecutive || warehouse) ? null : orderRepository.getTotalBalance();
        BigDecimal totalPayables = (!isExecutive || warehouse) ? null : purchaseOrderRepository.getTotalBalance();

        var recentPage = PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt"));
        List<OrderDTO> recentOrders = warehouse ? null
                : (accessControlService.isSales(currentUser)
                    ? orderRepository.findByCreatedByUsername(currentUser.getUsername(), recentPage)
                    : orderRepository.findAll(recentPage))
                    .stream()
                    .map(orderMapper::toDTO)
                    .collect(Collectors.toList());

        // Order status breakdown across all order statuses
        Map<String, Long> orderStatusBreakdown = new HashMap<>();
        for (Order.OrderStatus status : Order.OrderStatus.values()) {
            orderStatusBreakdown.put(status.name(), 0L);
        }

        orderRepository.countByStatus().forEach(row ->
                orderStatusBreakdown.put(row.getStatus().name(), row.getCount()));
        long pendingOrders = orderStatusBreakdown.get(Order.OrderStatus.PENDING.name());

        // Monthly revenue for the last 6 months (executive only)
        Map<String, BigDecimal> monthlyRevenue = (!isExecutive || warehouse) ? null : new java.util.LinkedHashMap<>();
        if (isExecutive && !warehouse) {
            for (int i = 5; i >= 0; i--) {
                LocalDate monthDate = now.minusMonths(i);
                LocalDate monthStart = monthDate.with(TemporalAdjusters.firstDayOfMonth());
                LocalDate monthEnd = monthDate.with(TemporalAdjusters.lastDayOfMonth());
                String monthLabel = monthDate.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH);
                BigDecimal rev = i == 0 ? totalRevenue : paymentRepository.getTotalPaymentsBetweenDates(monthStart, monthEnd);
                monthlyRevenue.put(monthLabel, rev != null ? rev : BigDecimal.ZERO);
            }
        }

        List<DashboardDTO.ProductSalesDTO> topProducts = null;
        if (!warehouse) {
            topProducts = orderRepository
                    .findTopProductSales(Order.OrderStatus.CANCELLED, PageRequest.of(0, 5)).stream()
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
