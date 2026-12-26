package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Payment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    java.util.Optional<Payment> findByIdForUpdate(@Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id and p.storeId = :storeId")
    java.util.Optional<Payment> findByIdAndStoreIdForUpdate(@Param("id") Long id, @Param("storeId") Long storeId);

    @EntityGraph(attributePaths = {"order", "order.customer", "receivedBy"})
    java.util.Optional<Payment> findByIdAndStoreId(Long id, Long storeId);
    boolean existsByIdAndStoreId(Long id, Long storeId);
    @EntityGraph(attributePaths = {"order", "order.customer", "receivedBy"})
    List<Payment> findByStoreId(Long storeId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.order.id = :orderId order by p.id")
    List<Payment> findForOrderForUpdate(@Param("orderId") Long orderId);

    @Query("select p.order.id from Payment p where p.id = :id")
    java.util.Optional<Long> findOrderIdById(@Param("id") Long id);

    @Query("select p.order.id from Payment p where p.id = :id and p.storeId = :storeId")
    java.util.Optional<Long> findOrderIdByIdAndStoreId(@Param("id") Long id, @Param("storeId") Long storeId);

    java.util.Optional<Payment> findByPaymentNumber(String paymentNumber);
    java.util.Optional<Payment> findByPaymentNumberAndStoreId(String paymentNumber, Long storeId);
    List<Payment> findByOrderId(Long orderId);
    @EntityGraph(attributePaths = {"order", "order.customer", "receivedBy"})
    List<Payment> findByStoreIdAndOrderId(Long storeId, Long orderId);
    List<Payment> findByOrderCreatedByUsername(String username);
    @EntityGraph(attributePaths = {"order", "order.customer", "receivedBy"})
    List<Payment> findByStoreIdAndOrderCreatedByUsername(Long storeId, String username);
    
    @Query("SELECT SUM(p.amount) FROM Payment p WHERE p.paymentDate BETWEEN :startDate AND :endDate")
    BigDecimal getTotalPaymentsBetweenDates(@Param("startDate") LocalDate startDate, 
                                            @Param("endDate") LocalDate endDate);

    @Query("SELECT SUM(p.amount) FROM Payment p WHERE p.storeId = :storeId AND p.paymentDate BETWEEN :startDate AND :endDate")
    BigDecimal getTotalPaymentsBetweenDatesByStoreId(@Param("storeId") Long storeId,
                                                     @Param("startDate") LocalDate startDate,
                                                     @Param("endDate") LocalDate endDate);

    interface MonthlyPaymentTotal {
        Integer getYearNum();
        Integer getMonthNum();
        BigDecimal getTotal();
    }

    @Query("SELECT YEAR(p.paymentDate) AS yearNum, MONTH(p.paymentDate) AS monthNum, SUM(p.amount) AS total " +
           "FROM Payment p WHERE p.storeId = :storeId AND p.paymentDate BETWEEN :startDate AND :endDate " +
           "GROUP BY YEAR(p.paymentDate), MONTH(p.paymentDate)")
    List<MonthlyPaymentTotal> getMonthlyPaymentsBetweenDatesByStoreId(@Param("storeId") Long storeId,
                                                                      @Param("startDate") LocalDate startDate,
                                                                      @Param("endDate") LocalDate endDate);
}
