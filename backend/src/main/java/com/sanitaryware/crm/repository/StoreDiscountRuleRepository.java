package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.StoreDiscountRule;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreDiscountRuleRepository extends JpaRepository<StoreDiscountRule, Long> {
    List<StoreDiscountRule> findByStoreIdOrderByIdDesc(Long storeId);

    List<StoreDiscountRule> findByStoreIdAndIsActiveTrue(Long storeId);

    Optional<StoreDiscountRule> findByIdAndStoreId(Long id, Long storeId);
}
