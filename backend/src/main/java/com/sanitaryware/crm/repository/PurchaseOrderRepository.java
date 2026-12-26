package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.PurchaseOrder;
import com.sanitaryware.crm.entity.PurchaseOrderItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PurchaseOrder p where p.id = :id")
    Optional<PurchaseOrder> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PurchaseOrder p where p.id = :id and p.storeId = :storeId")
    Optional<PurchaseOrder> findByIdAndStoreIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id,
                                                        @org.springframework.data.repository.query.Param("storeId") Long storeId);

    @EntityGraph(attributePaths = {"distributor"})
    Optional<PurchaseOrder> findByIdAndStoreId(Long id, Long storeId);
    @EntityGraph(attributePaths = {"distributor"})
    Page<PurchaseOrder> findByStoreId(Long storeId, Pageable pageable);
    @EntityGraph(attributePaths = {"distributor"})
    List<PurchaseOrder> findByStoreId(Long storeId);

    @Query("SELECT i FROM PurchaseOrderItem i LEFT JOIN FETCH i.product WHERE i.purchaseOrder.id IN :poIds ORDER BY i.id ASC")
    List<PurchaseOrderItem> findItemsWithProductByPoIds(@org.springframework.data.repository.query.Param("poIds") java.util.Collection<Long> poIds);

    @Query("select p.distributor.id from PurchaseOrder p where p.id = :id")
    Optional<Long> findDistributorIdById(@org.springframework.data.repository.query.Param("id") Long id);

    @Query("select p.distributor.id from PurchaseOrder p where p.id = :id and p.storeId = :storeId")
    Optional<Long> findDistributorIdByIdAndStoreId(@org.springframework.data.repository.query.Param("id") Long id,
                                                   @org.springframework.data.repository.query.Param("storeId") Long storeId);

    @Query("SELECT COALESCE(SUM(po.balanceAmount), 0) FROM PurchaseOrder po WHERE po.status <> 'CANCELLED'")
    BigDecimal getTotalBalance();

    @Query("SELECT COALESCE(SUM(po.balanceAmount), 0) FROM PurchaseOrder po WHERE po.storeId = :storeId AND po.status <> 'CANCELLED'")
    BigDecimal getTotalBalanceByStoreId(@org.springframework.data.repository.query.Param("storeId") Long storeId);

    Optional<PurchaseOrder> findByPoNumber(String poNumber);
    Optional<PurchaseOrder> findByPoNumberAndStoreId(String poNumber, Long storeId);
    Optional<PurchaseOrder> findByInvoicePdfPath(String invoicePdfPath);
    Page<PurchaseOrder> findByStatus(PurchaseOrder.POStatus status, Pageable pageable);
    Page<PurchaseOrder> findByStoreIdAndStatus(Long storeId, PurchaseOrder.POStatus status, Pageable pageable);
    List<PurchaseOrder> findByDistributorId(Long distributorId);
    @EntityGraph(attributePaths = {"distributor"})
    List<PurchaseOrder> findByStoreIdAndDistributorId(Long storeId, Long distributorId);
    long countByDistributorId(Long distributorId);
    long countByStoreIdAndDistributorId(Long storeId, Long distributorId);

    @Query("SELECT COALESCE(SUM(po.total), 0) FROM PurchaseOrder po WHERE po.status <> 'CANCELLED' AND po.orderDate BETWEEN :start AND :end")
    BigDecimal getTotalPurchasesBetweenDates(LocalDate start, LocalDate end);

    @Query("SELECT COALESCE(SUM(po.balanceAmount), 0) FROM PurchaseOrder po WHERE po.status <> 'CANCELLED' AND po.balanceAmount > 0")
    BigDecimal getTotalOutstandingPayables();

    long countByStatus(PurchaseOrder.POStatus status);

    interface DistributorSupplierInfo {
        Long getDistributorId();
        String getDistributorName();
    }

    interface ProductSupplierInfo {
        Long getProductId();
        Long getDistributorId();
        String getDistributorName();
    }

    @Query("SELECT poi.product.id AS productId, poi.purchaseOrder.distributor.id AS distributorId, " +
           "poi.purchaseOrder.distributor.name AS distributorName FROM PurchaseOrderItem poi " +
           "WHERE poi.purchaseOrder.storeId = :storeId AND poi.product.id IN :productIds " +
           "AND poi.purchaseOrder.orderDate = (SELECT MAX(p2.purchaseOrder.orderDate) FROM PurchaseOrderItem p2 " +
           "WHERE p2.purchaseOrder.storeId = :storeId AND p2.product.id = poi.product.id) " +
           "AND poi.id = (SELECT MAX(p3.id) FROM PurchaseOrderItem p3 WHERE p3.purchaseOrder.storeId = :storeId " +
           "AND p3.product.id = poi.product.id AND p3.purchaseOrder.orderDate = poi.purchaseOrder.orderDate)")
    List<ProductSupplierInfo> findLatestSuppliersForProductsByStoreId(
            @org.springframework.data.repository.query.Param("storeId") Long storeId,
            @org.springframework.data.repository.query.Param("productIds") java.util.Collection<Long> productIds);

    @Query("SELECT poi.purchaseOrder.distributor.id AS distributorId, poi.purchaseOrder.distributor.name AS distributorName " +
           "FROM PurchaseOrderItem poi WHERE poi.product.id = :productId ORDER BY poi.purchaseOrder.orderDate DESC")
    List<DistributorSupplierInfo> findRecentSuppliersForProduct(@org.springframework.data.repository.query.Param("productId") Long productId, Pageable pageable);

    @Query("SELECT poi.purchaseOrder.distributor.id AS distributorId, poi.purchaseOrder.distributor.name AS distributorName " +
           "FROM PurchaseOrderItem poi WHERE poi.purchaseOrder.storeId = :storeId AND poi.product.id = :productId ORDER BY poi.purchaseOrder.orderDate DESC")
    List<DistributorSupplierInfo> findRecentSuppliersForProductByStoreId(@org.springframework.data.repository.query.Param("storeId") Long storeId,
                                                                         @org.springframework.data.repository.query.Param("productId") Long productId,
                                                                         Pageable pageable);
}
