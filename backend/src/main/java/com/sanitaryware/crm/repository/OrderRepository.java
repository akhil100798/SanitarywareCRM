package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.OrderItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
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

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id and o.storeId = :storeId")
    Optional<Order> findByIdAndStoreIdForUpdate(@Param("id") Long id, @Param("storeId") Long storeId);

    @EntityGraph(attributePaths = {"customer", "createdBy", "quotation"})
    Optional<Order> findByIdAndStoreId(Long id, Long storeId);
    boolean existsByIdAndStoreId(Long id, Long storeId);
    long countByStoreId(Long storeId);

    interface StoreOrderCount {
        Long getStoreId();
        Long getCount();
    }

    @Query("SELECT o.storeId AS storeId, COUNT(o) AS count FROM Order o GROUP BY o.storeId")
    List<StoreOrderCount> countOrdersGroupedByStoreId();
    @EntityGraph(attributePaths = {"customer", "createdBy", "quotation"})
    Page<Order> findByStoreId(Long storeId, Pageable pageable);
    @EntityGraph(attributePaths = {"customer", "createdBy", "quotation"})
    List<Order> findByStoreId(Long storeId);

    @Query("SELECT i FROM OrderItem i LEFT JOIN FETCH i.product WHERE i.order.id IN :orderIds ORDER BY i.id ASC")
    List<OrderItem> findItemsWithProductByOrderIds(@Param("orderIds") java.util.Collection<Long> orderIds);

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

    @Query("SELECT o.status AS status, COUNT(o) AS count FROM Order o WHERE o.storeId = :storeId GROUP BY o.status")
    List<StatusCount> countByStatusAndStoreId(@Param("storeId") Long storeId);

    @Query("SELECT COALESCE(SUM(o.balanceAmount), 0) FROM Order o WHERE o.status <> 'CANCELLED'")
    BigDecimal getTotalBalance();

    @Query("SELECT COALESCE(SUM(o.balanceAmount), 0) FROM Order o WHERE o.storeId = :storeId AND o.status <> 'CANCELLED'")
    BigDecimal getTotalBalanceByStoreId(@Param("storeId") Long storeId);

    @Query("SELECT i.product.name AS productName, SUM(i.quantity) AS quantitySold, " +
           "SUM(i.lineTotal) AS totalRevenue FROM OrderItem i WHERE i.order.status <> :excludedStatus " +
           "GROUP BY i.product.name ORDER BY SUM(i.lineTotal) DESC, i.product.name ASC")
    List<ProductSales> findTopProductSales(@Param("excludedStatus") Order.OrderStatus excludedStatus, Pageable pageable);

    @Query("SELECT i.product.name AS productName, SUM(i.quantity) AS quantitySold, " +
           "SUM(i.lineTotal) AS totalRevenue FROM OrderItem i WHERE i.order.storeId = :storeId AND i.order.status <> :excludedStatus " +
           "GROUP BY i.product.name ORDER BY SUM(i.lineTotal) DESC, i.product.name ASC")
    List<ProductSales> findTopProductSalesByStoreId(@Param("storeId") Long storeId,
                                                    @Param("excludedStatus") Order.OrderStatus excludedStatus,
                                                    Pageable pageable);

    @Query("SELECT i.product.id AS productId, SUM(i.quantity) AS totalSold " +
           "FROM OrderItem i " +
           "WHERE i.order.orderDate >= :sinceDate AND i.order.status <> :excludedStatus " +
           "GROUP BY i.product.id")
    List<ProductSalesVelocity> findSalesVelocitySince(@Param("sinceDate") LocalDate sinceDate,
                                                      @Param("excludedStatus") Order.OrderStatus excludedStatus);

    @Query("SELECT i.product.id AS productId, SUM(i.quantity) AS totalSold " +
           "FROM OrderItem i " +
           "WHERE i.order.storeId = :storeId AND i.order.orderDate >= :sinceDate AND i.order.status <> :excludedStatus " +
           "GROUP BY i.product.id")
    List<ProductSalesVelocity> findSalesVelocitySinceByStoreId(@Param("storeId") Long storeId,
                                                               @Param("sinceDate") LocalDate sinceDate,
                                                               @Param("excludedStatus") Order.OrderStatus excludedStatus);

    @Query("SELECT i.product.id AS productId, MAX(i.order.orderDate) AS lastSoldDate " +
           "FROM OrderItem i " +
           "WHERE i.order.status <> :excludedStatus " +
           "GROUP BY i.product.id")
    List<ProductLastSold> findLastSoldDates(@Param("excludedStatus") Order.OrderStatus excludedStatus);

    @Query("SELECT i.product.id AS productId, MAX(i.order.orderDate) AS lastSoldDate " +
           "FROM OrderItem i " +
           "WHERE i.order.storeId = :storeId AND i.order.status <> :excludedStatus " +
           "GROUP BY i.product.id")
    List<ProductLastSold> findLastSoldDatesByStoreId(@Param("storeId") Long storeId,
                                                     @Param("excludedStatus") Order.OrderStatus excludedStatus);

    @Query("SELECT o FROM Order o WHERE o.balanceAmount > 0 AND o.status <> 'CANCELLED' ORDER BY o.orderDate ASC")
    List<Order> findPendingBalanceOrders();

    @Query("SELECT o FROM Order o WHERE o.storeId = :storeId AND o.balanceAmount > 0 AND o.status <> 'CANCELLED' ORDER BY o.orderDate ASC")
    List<Order> findPendingBalanceOrdersByStoreId(@Param("storeId") Long storeId);

    Optional<Order> findByOrderNumber(String orderNumber);
    Optional<Order> findByOrderNumberAndStoreId(String orderNumber, Long storeId);
    Optional<Order> findByBillPadImageUrl(String billPadImageUrl);
    Page<Order> findByCreatedByUsername(String username, Pageable pageable);
    @EntityGraph(attributePaths = {"customer", "createdBy", "quotation"})
    Page<Order> findByStoreIdAndCreatedByUsername(Long storeId, String username, Pageable pageable);
    Page<Order> findByCustomerId(Long customerId, Pageable pageable);
    List<Order> findByCustomerId(Long customerId);
    @EntityGraph(attributePaths = {"customer", "createdBy", "quotation"})
    List<Order> findByStoreIdAndCustomerId(Long storeId, Long customerId);
    List<Order> findByCustomerIdAndCreatedByUsername(Long customerId, String username);
    @EntityGraph(attributePaths = {"customer", "createdBy", "quotation"})
    List<Order> findByStoreIdAndCustomerIdAndCreatedByUsername(Long storeId, Long customerId, String username);
    Page<Order> findByStatus(Order.OrderStatus status,Pageable pageable);
    @EntityGraph(attributePaths = {"customer", "createdBy", "quotation"})
    Page<Order> findByStoreIdAndStatus(Long storeId, Order.OrderStatus status, Pageable pageable);
    
    @Query("SELECT o FROM Order o WHERE o.orderDate BETWEEN :startDate AND :endDate")
    List<Order> findOrdersBetweenDates(@Param("startDate") LocalDate startDate, 
                                       @Param("endDate") LocalDate endDate);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.items LEFT JOIN FETCH o.customer " +
           "WHERE o.orderDate BETWEEN :startDate AND :endDate ORDER BY o.orderDate DESC")
    List<Order> findReportOrdersBetweenDates(@Param("startDate") LocalDate startDate,
                                             @Param("endDate") LocalDate endDate);

    @Query("SELECT DISTINCT o FROM Order o " +
           "LEFT JOIN FETCH o.items i " +
           "LEFT JOIN FETCH i.product p " +
           "LEFT JOIN FETCH p.brand " +
           "LEFT JOIN FETCH o.customer " +
           "WHERE o.storeId = :storeId AND o.orderDate BETWEEN :startDate AND :endDate ORDER BY o.orderDate DESC")
    List<Order> findReportOrdersBetweenDatesByStoreId(@Param("storeId") Long storeId,
                                                      @Param("startDate") LocalDate startDate,
                                                      @Param("endDate") LocalDate endDate);

    @Query("SELECT DISTINCT o FROM Order o " +
           "LEFT JOIN FETCH o.items i " +
           "LEFT JOIN FETCH i.product p " +
           "LEFT JOIN FETCH p.brand " +
           "LEFT JOIN FETCH o.customer " +
           "WHERE o.storeId = :storeId ORDER BY o.orderDate DESC")
    List<Order> findReportOrdersByStoreId(@Param("storeId") Long storeId);

    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.customer WHERE o.status <> :excludedStatus " +
           "ORDER BY o.orderDate ASC")
    List<Order> findNonCancelledOrdersForAging(@Param("excludedStatus") Order.OrderStatus excludedStatus);

    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.customer WHERE o.storeId = :storeId AND o.status <> :excludedStatus " +
           "ORDER BY o.orderDate ASC")
    List<Order> findNonCancelledOrdersForAgingByStoreId(@Param("storeId") Long storeId,
                                                        @Param("excludedStatus") Order.OrderStatus excludedStatus);
    
    @Query("SELECT COUNT(o) FROM Order o WHERE o.orderDate = :date")
    Long countOrdersByDate(@Param("date") LocalDate date);

    @Query("SELECT COUNT(o) FROM Order o WHERE o.storeId = :storeId AND o.orderDate = :date")
    Long countOrdersByDateAndStoreId(@Param("storeId") Long storeId, @Param("date") LocalDate date);
}
