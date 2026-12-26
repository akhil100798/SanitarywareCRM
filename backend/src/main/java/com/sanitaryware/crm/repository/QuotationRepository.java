package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Quotation;
import com.sanitaryware.crm.entity.QuotationItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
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

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from Quotation q where q.id = :id and q.storeId = :storeId")
    Optional<Quotation> findByIdAndStoreIdForUpdate(@Param("id") Long id, @Param("storeId") Long storeId);

    @EntityGraph(attributePaths = {"customer", "createdBy"})
    Optional<Quotation> findByIdAndStoreId(Long id, Long storeId);
    Optional<Quotation> findByQuotationNumber(String quotationNumber);
    Optional<Quotation> findByQuotationNumberAndStoreId(String quotationNumber, Long storeId);
    @EntityGraph(attributePaths = {"customer", "createdBy"})
    Optional<Quotation> findByShareToken(String shareToken);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from Quotation q where q.shareToken = :shareToken")
    Optional<Quotation> findByShareTokenForUpdate(@Param("shareToken") String shareToken);
    @EntityGraph(attributePaths = {"customer", "createdBy"})
    Page<Quotation> findByStoreId(Long storeId, Pageable pageable);
    Page<Quotation> findByCreatedByUsername(String username, Pageable pageable);
    @EntityGraph(attributePaths = {"customer", "createdBy"})
    Page<Quotation> findByStoreIdAndCreatedByUsername(Long storeId, String username, Pageable pageable);
    Page<Quotation> findByCustomerId(Long customerId, Pageable pageable);
    List<Quotation> findByCustomerId(Long customerId);
    @EntityGraph(attributePaths = {"customer", "createdBy"})
    List<Quotation> findByStoreIdAndCustomerId(Long storeId, Long customerId);
    List<Quotation> findByCustomerIdAndCreatedByUsername(Long customerId, String username);
    @EntityGraph(attributePaths = {"customer", "createdBy"})
    List<Quotation> findByStoreIdAndCustomerIdAndCreatedByUsername(Long storeId, Long customerId, String username);

    @Query("SELECT i FROM QuotationItem i LEFT JOIN FETCH i.product WHERE i.quotation.id IN :quotationIds ORDER BY i.id ASC")
    List<QuotationItem> findItemsWithProductByQuotationIds(@Param("quotationIds") java.util.Collection<Long> quotationIds);
    Page<Quotation> findByStatus(Quotation.QuotationStatus status, Pageable pageable);
    Page<Quotation> findByStoreIdAndStatus(Long storeId, Quotation.QuotationStatus status, Pageable pageable);
    
    @Query("SELECT q FROM Quotation q WHERE q.validUntil < :today AND q.status = 'SENT'")
    List<Quotation> findExpiredQuotations(@Param("today") LocalDate today);

    @Query("SELECT q FROM Quotation q WHERE q.storeId = :storeId AND q.validUntil < :today AND q.status = 'SENT'")
    List<Quotation> findExpiredQuotationsByStoreId(@Param("storeId") Long storeId, @Param("today") LocalDate today);

    @Query("SELECT q FROM Quotation q WHERE q.status IN ('DRAFT', 'SENT') AND q.validUntil BETWEEN :startDate AND :endDate ORDER BY q.validUntil ASC")
    List<Quotation> findExpiringQuotations(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query("SELECT q FROM Quotation q WHERE q.storeId = :storeId AND q.status IN ('DRAFT', 'SENT') AND q.validUntil BETWEEN :startDate AND :endDate ORDER BY q.validUntil ASC")
    List<Quotation> findExpiringQuotationsByStoreId(@Param("storeId") Long storeId, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    @Query("SELECT COUNT(q) FROM Quotation q WHERE q.quotationDate = :date")
    Long countQuotationsByDate(@Param("date") LocalDate date);

    @Query("SELECT COUNT(q) FROM Quotation q WHERE q.storeId = :storeId AND q.quotationDate = :date")
    Long countQuotationsByDateAndStoreId(@Param("storeId") Long storeId, @Param("date") LocalDate date);
}
