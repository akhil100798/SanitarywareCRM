package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Quotation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface QuotationRepository extends JpaRepository<Quotation, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from Quotation q where q.id = :id")
    Optional<Quotation> findByIdForUpdate(@Param("id") Long id);

    Optional<Quotation> findByQuotationNumber(String quotationNumber);
    Optional<Quotation> findByShareToken(String shareToken);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from Quotation q where q.shareToken = :shareToken")
    Optional<Quotation> findByShareTokenForUpdate(@Param("shareToken") String shareToken);
    Page<Quotation> findByCreatedByUsername(String username, Pageable pageable);
    Page<Quotation> findByCustomerId(Long customerId, Pageable pageable);
    List<Quotation> findByCustomerId(Long customerId);
    List<Quotation> findByCustomerIdAndCreatedByUsername(Long customerId, String username);
    Page<Quotation> findByStatus(Quotation.QuotationStatus status, Pageable pageable);
    
    @Query("SELECT q FROM Quotation q WHERE q.validUntil < :today AND q.status = 'SENT'")
    List<Quotation> findExpiredQuotations(@Param("today") LocalDate today);

    @Query("SELECT q FROM Quotation q WHERE q.status IN ('DRAFT', 'SENT') AND q.validUntil BETWEEN :startDate AND :endDate ORDER BY q.validUntil ASC")
    List<Quotation> findExpiringQuotations(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    @Query("SELECT COUNT(q) FROM Quotation q WHERE q.quotationDate = :date")
    Long countQuotationsByDate(@Param("date") LocalDate date);
}
