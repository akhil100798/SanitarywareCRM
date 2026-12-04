package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.DiscountResolutionDTO;
import com.sanitaryware.crm.dto.StoreDiscountRuleDTO;
import java.time.LocalDate;
import java.util.List;

public interface StoreDiscountRuleService {
    List<StoreDiscountRuleDTO> getRules();
    StoreDiscountRuleDTO getRule(Long id);
    StoreDiscountRuleDTO create(StoreDiscountRuleDTO request);
    StoreDiscountRuleDTO update(Long id, StoreDiscountRuleDTO request);
    void delete(Long id);
    DiscountResolutionDTO resolve(Long productId, Long customerId, LocalDate asOfDate);
}
