package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.StoreDiscountRule;
import java.util.List;
import java.util.Optional;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StoreDiscountRuleRepository extends JpaRepository<StoreDiscountRule, Long> {
    List<StoreDiscountRule> findByStoreIdOrderByIdDesc(Long storeId);

    List<StoreDiscountRule> findByStoreIdAndIsActiveTrue(Long storeId);

    Optional<StoreDiscountRule> findByIdAndStoreId(Long id, Long storeId);

    @Query("select r from StoreDiscountRule r where r.storeId = :storeId and r.isActive = true "
            + "and (:excludeId is null or r.id <> :excludeId) "
            + "and ((:brandId is null and r.brandId is null) or r.brandId = :brandId) "
            + "and ((:categoryId is null and r.categoryId is null) or r.categoryId = :categoryId) "
            + "and ((:customerType is null and r.customerType is null) or r.customerType = :customerType) "
            + "and (:effectiveTo is null or r.effectiveFrom is null or r.effectiveFrom <= :effectiveTo) "
            + "and (:effectiveFrom is null or r.effectiveTo is null or r.effectiveTo >= :effectiveFrom)")
    Optional<StoreDiscountRule> findOverlappingActiveRule(
            @Param("storeId") Long storeId,
            @Param("brandId") Long brandId,
            @Param("categoryId") Long categoryId,
            @Param("customerType") String customerType,
            @Param("effectiveFrom") LocalDate effectiveFrom,
            @Param("effectiveTo") LocalDate effectiveTo,
            @Param("excludeId") Long excludeId);
}
