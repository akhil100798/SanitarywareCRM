package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.DistributorPayment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface DistributorPaymentRepository extends JpaRepository<DistributorPayment, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from DistributorPayment p where p.id = :id")
    java.util.Optional<DistributorPayment> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from DistributorPayment p where p.id = :id and p.storeId = :storeId")
    java.util.Optional<DistributorPayment> findByIdAndStoreIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id,
                                                                      @org.springframework.data.repository.query.Param("storeId") Long storeId);

    Optional<DistributorPayment> findByIdAndStoreId(Long id, Long storeId);
    boolean existsByIdAndStoreId(Long id, Long storeId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from DistributorPayment p where p.purchaseOrder.id = :id order by p.id")
    List<DistributorPayment> findForPurchaseOrderForUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    Optional<DistributorPayment> findByPaymentNumber(String paymentNumber);
    Optional<DistributorPayment> findByPaymentNumberAndStoreId(String paymentNumber, Long storeId);
    List<DistributorPayment> findByPurchaseOrderId(Long purchaseOrderId);
    List<DistributorPayment> findByStoreIdAndPurchaseOrderId(Long storeId, Long purchaseOrderId);
    Page<DistributorPayment> findAll(Pageable pageable);
    Page<DistributorPayment> findByStoreId(Long storeId, Pageable pageable);

    @Query("SELECT COALESCE(SUM(dp.amount), 0) FROM DistributorPayment dp WHERE dp.paymentDate BETWEEN :start AND :end")
    BigDecimal getTotalDistributorPaymentsBetweenDates(LocalDate start, LocalDate end);

    @Query("SELECT COALESCE(SUM(dp.amount), 0) FROM DistributorPayment dp WHERE dp.storeId = :storeId AND dp.paymentDate BETWEEN :start AND :end")
    BigDecimal getTotalDistributorPaymentsBetweenDatesByStoreId(@org.springframework.data.repository.query.Param("storeId") Long storeId,
                                                                @org.springframework.data.repository.query.Param("start") LocalDate start,
                                                                @org.springframework.data.repository.query.Param("end") LocalDate end);
}
