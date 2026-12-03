package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Order;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    interface StatusCount {
        Order.OrderStatus getStatus();
        Long getCount();
    }

    interface ProductSales {
        String getProductName();
        Long getQuantitySold();
        BigDecimal getTotalRevenue();
    }

    interface ProductSalesVelocity {
        Long getProductId();
        Long getTotalSold();
    }

    interface ProductLastSold {
        Long getProductId();
        LocalDate getLastSoldDate();
    }

    @Query("SELECT o.status AS status, COUNT(o) AS count FROM Order o GROUP BY o.status")
    List<StatusCount> countByStatus();

    @Query("SELECT COALESCE(SUM(o.balanceAmount), 0) FROM Order o WHERE o.status <> 'CANCELLED'")
    BigDecimal getTotalBalance();

    @Query("SELECT i.product.name AS productName, SUM(i.quantity) AS quantitySold, " +
           "SUM(i.lineTotal) AS totalRevenue FROM OrderItem i WHERE i.order.status <> :excludedStatus " +
           "GROUP BY i.product.name ORDER BY SUM(i.lineTotal) DESC, i.product.name ASC")
    List<ProductSales> findTopProductSales(@Param("excludedStatus") Order.OrderStatus excludedStatus, Pageable pageable);

    @Query("SELECT i.product.id AS productId, SUM(i.quantity) AS totalSold " +
           "FROM OrderItem i " +
           "WHERE i.order.orderDate >= :sinceDate AND i.order.status <> :excludedStatus " +
           "GROUP BY i.product.id")
    List<ProductSalesVelocity> findSalesVelocitySince(@Param("sinceDate") LocalDate sinceDate,
                                                      @Param("excludedStatus") Order.OrderStatus excludedStatus);

    @Query("SELECT i.product.id AS productId, MAX(i.order.orderDate) AS lastSoldDate " +
           "FROM OrderItem i " +
           "WHERE i.order.status <> :excludedStatus " +
           "GROUP BY i.product.id")
    List<ProductLastSold> findLastSoldDates(@Param("excludedStatus") Order.OrderStatus excludedStatus);

    @Query("SELECT o FROM Order o WHERE o.balanceAmount > 0 AND o.status <> 'CANCELLED' ORDER BY o.orderDate ASC")
    List<Order> findPendingBalanceOrders();

    Optional<Order> findByOrderNumber(String orderNumber);
    Optional<Order> findByBillPadImageUrl(String billPadImageUrl);
    Page<Order> findByCreatedByUsername(String username, Pageable pageable);
    Page<Order> findByCustomerId(Long customerId, Pageable pageable);
    List<Order> findByCustomerId(Long customerId);
    List<Order> findByCustomerIdAndCreatedByUsername(Long customerId, String username);
    Page<Order> findByStatus(Order.OrderStatus status,Pageable pageable);
    
    @Query("SELECT o FROM Order o WHERE o.orderDate BETWEEN :startDate AND :endDate")
    List<Order> findOrdersBetweenDates(@Param("startDate") LocalDate startDate, 
                                       @Param("endDate") LocalDate endDate);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.items LEFT JOIN FETCH o.customer " +
           "WHERE o.orderDate BETWEEN :startDate AND :endDate ORDER BY o.orderDate DESC")
    List<Order> findReportOrdersBetweenDates(@Param("startDate") LocalDate startDate,
                                             @Param("endDate") LocalDate endDate);

    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.customer WHERE o.status <> :excludedStatus " +
           "ORDER BY o.orderDate ASC")
    List<Order> findNonCancelledOrdersForAging(@Param("excludedStatus") Order.OrderStatus excludedStatus);
    
    @Query("SELECT COUNT(o) FROM Order o WHERE o.orderDate = :date")
    Long countOrdersByDate(@Param("date") LocalDate date);
}
