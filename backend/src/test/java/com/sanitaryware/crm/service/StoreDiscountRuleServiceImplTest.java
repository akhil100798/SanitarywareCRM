package com.sanitaryware.crm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sanitaryware.crm.dto.StoreDiscountRuleDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.StoreDiscountRule;
import com.sanitaryware.crm.exception.ConflictException;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.StoreDiscountRuleRepository;
import com.sanitaryware.crm.security.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StoreDiscountRuleServiceImplTest {
    @Mock private StoreDiscountRuleRepository ruleRepository;
    @Mock private BrandRepository brandRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private DiscountResolutionService discountResolutionService;
    @InjectMocks private StoreDiscountRuleServiceImpl service;

    @BeforeEach
    void setTenant() { TenantContext.setStoreId(1L); }

    @AfterEach
    void clearTenant() { TenantContext.clear(); }

    @Test
    void rejectsOverlappingActiveRuleForSameScopeWithConflict() {
        Brand brand = new Brand();
        brand.setId(7L);
        brand.setStoreId(1L);
        when(brandRepository.findByIdAndStoreId(7L, 1L)).thenReturn(Optional.of(brand));
        when(ruleRepository.findOverlappingActiveRule(eq(1L), eq(7L), eq(null), eq(null),
                eq(LocalDate.of(2026, 1, 1)), eq(LocalDate.of(2026, 3, 31)), eq(null)))
                .thenReturn(Optional.of(StoreDiscountRule.builder().id(88L).build()));

        ConflictException conflict = assertThrows(ConflictException.class,
                () -> service.create(ruleRequest(true)));

        assertEquals("An active discount rule with the same scope already overlaps these effective dates",
                conflict.getMessage());
    }

    @Test
    void allowsRuleWhenExistingSameScopeRuleIsInactive() {
        Brand brand = new Brand();
        brand.setId(7L);
        brand.setStoreId(1L);
        when(brandRepository.findByIdAndStoreId(7L, 1L)).thenReturn(Optional.of(brand));
        when(ruleRepository.save(org.mockito.ArgumentMatchers.any(StoreDiscountRule.class)))
                .thenAnswer(invocation -> {
                    StoreDiscountRule rule = invocation.getArgument(0);
                    rule.setId(33L);
                    rule.setStoreId(1L);
                    return rule;
                });

        service.create(ruleRequest(false));

        verify(ruleRepository).save(org.mockito.ArgumentMatchers.argThat(rule -> Boolean.FALSE.equals(rule.getIsActive())));
    }

    @Test
    void deleteRemovesRuleScopedToCurrentStore() {
        StoreDiscountRule rule = StoreDiscountRule.builder().id(9L).storeId(1L).build();
        when(ruleRepository.findByIdAndStoreId(9L, 1L)).thenReturn(Optional.of(rule));

        service.delete(9L);

        verify(ruleRepository).delete(rule);
    }

    private StoreDiscountRuleDTO ruleRequest(boolean active) {
        StoreDiscountRuleDTO request = new StoreDiscountRuleDTO();
        request.setBrandId(7L);
        request.setDiscountPercent(new BigDecimal("5.00"));
        request.setMaxDiscountPercent(new BigDecimal("10.00"));
        request.setEffectiveFrom(LocalDate.of(2026, 1, 1));
        request.setEffectiveTo(LocalDate.of(2026, 3, 31));
        request.setIsActive(active);
        return request;
    }
}
