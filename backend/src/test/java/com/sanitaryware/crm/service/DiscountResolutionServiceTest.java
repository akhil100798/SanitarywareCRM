package com.sanitaryware.crm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.sanitaryware.crm.dto.DiscountResolutionDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.StoreDiscountRule;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.repository.CustomerRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.StoreDiscountRuleRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DiscountResolutionServiceTest {
    @Mock private StoreDiscountRuleRepository ruleRepository;
    @Mock private ProductRepository productRepository;
    @Mock private CustomerRepository customerRepository;

    private DiscountResolutionService service;
    private Product product;
    private Customer customer;

    @BeforeEach
    void setUp() {
        service = new DiscountResolutionService(ruleRepository, productRepository, customerRepository);
        Category category = category(30L, null);
        Brand brand = brand(20L);
        product = new Product();
        product.setId(10L);
        product.setStoreId(1L);
        product.setBrand(brand);
        product.setCategory(category);
        customer = new Customer();
        customer.setId(40L);
        customer.setStoreId(1L);
        customer.setCustomerType(Customer.CustomerType.WHOLESALE);

        when(productRepository.findByIdAndStoreId(10L, 1L)).thenReturn(Optional.of(product));
        when(customerRepository.findByIdAndStoreId(40L, 1L)).thenReturn(Optional.of(customer));
    }

    @Test
    void resolvesStrictFiveTierPrecedenceInOrder() {
        StoreDiscountRule brandCategoryType = rule(1L, 20L, 30L, "WHOLESALE", 11, 15);
        StoreDiscountRule brandCategory = rule(2L, 20L, 30L, null, 9, 12);
        StoreDiscountRule category = rule(3L, null, 30L, null, 7, 10);
        StoreDiscountRule brand = rule(4L, 20L, null, null, 4, 6);

        when(ruleRepository.findByStoreIdAndIsActiveTrue(1L)).thenReturn(
                List.of(brandCategoryType, brandCategory, category, brand));
        assertScope("BRAND_CATEGORY_CUSTOMER_TYPE", 1L);

        when(ruleRepository.findByStoreIdAndIsActiveTrue(1L)).thenReturn(List.of(brandCategory, category, brand));
        assertScope("BRAND_CATEGORY", 2L);

        when(ruleRepository.findByStoreIdAndIsActiveTrue(1L)).thenReturn(List.of(category, brand));
        assertScope("CATEGORY", 3L);

        when(ruleRepository.findByStoreIdAndIsActiveTrue(1L)).thenReturn(List.of(brand));
        assertScope("BRAND", 4L);

        when(ruleRepository.findByStoreIdAndIsActiveTrue(1L)).thenReturn(List.of());
        DiscountResolutionDTO fallback = service.resolve(1L, 10L, 40L, LocalDate.of(2026, 1, 1));
        assertEquals("NONE", fallback.getMatchedScope());
        assertEquals(0, BigDecimal.ZERO.compareTo(fallback.getDiscountPercent()));
        assertEquals(0, BigDecimal.ZERO.compareTo(fallback.getMaxDiscountPercent()));
        assertEquals(null, fallback.getRuleId());
    }

    @Test
    void prefersNearestMatchingCategoryAndSkipsRulesOutsideEffectiveWindow() {
        Category parent = category(29L, null);
        Category child = category(30L, parent);
        product.setCategory(child);
        StoreDiscountRule expiredChildRule = rule(5L, null, 30L, null, 12, 16);
        expiredChildRule.setEffectiveTo(LocalDate.of(2025, 12, 31));
        StoreDiscountRule futureParentRule = rule(6L, null, 29L, null, 8, 11);
        futureParentRule.setEffectiveFrom(LocalDate.of(2026, 2, 1));
        StoreDiscountRule activeParentRule = rule(7L, null, 29L, null, 6, 9);
        activeParentRule.setEffectiveFrom(LocalDate.of(2026, 1, 1));
        activeParentRule.setEffectiveTo(LocalDate.of(2026, 1, 31));
        when(ruleRepository.findByStoreIdAndIsActiveTrue(1L))
                .thenReturn(List.of(expiredChildRule, futureParentRule, activeParentRule));

        DiscountResolutionDTO result = service.resolve(1L, 10L, 40L, LocalDate.of(2026, 1, 31));
        assertEquals("CATEGORY", result.getMatchedScope());
        assertEquals(7L, result.getRuleId());
        assertEquals(0, new BigDecimal("6").compareTo(result.getDiscountPercent()));

        DiscountResolutionDTO outsideWindow = service.resolve(1L, 10L, 40L, LocalDate.of(2026, 2, 1));
        assertEquals(6L, outsideWindow.getRuleId());
    }

    @Test
    void salesCannotExceedResolvedCapButManagementCanOverride() {
        when(ruleRepository.findByStoreIdAndIsActiveTrue(1L))
                .thenReturn(List.of(rule(8L, 20L, 30L, "WHOLESALE", 5, 10)));
        User sales = new User();
        sales.setRole(User.UserRole.SALES);
        var line = new DiscountResolutionService.DiscountLine(10L, new BigDecimal("10.01"));

        assertThrows(BusinessValidationException.class,
                () -> service.validateDiscounts(1L, 40L, LocalDate.now(), List.of(line), sales));

        User manager = new User();
        manager.setRole(User.UserRole.MANAGER);
        List<DiscountResolutionService.DiscountCapOverride> overrides = service.validateDiscounts(
                1L, 40L, LocalDate.now(), List.of(line), manager);
        assertEquals(1, overrides.size());
        assertEquals(8L, overrides.get(0).ruleId());

        assertTrue(service.validateDiscounts(1L, 40L, LocalDate.now(),
                List.of(new DiscountResolutionService.DiscountLine(10L, new BigDecimal("10.00"))), sales).isEmpty());
    }

    private void assertScope(String scope, Long ruleId) {
        DiscountResolutionDTO result = service.resolve(1L, 10L, 40L, LocalDate.of(2026, 1, 1));
        assertEquals(scope, result.getMatchedScope());
        assertEquals(ruleId, result.getRuleId());
    }

    private StoreDiscountRule rule(Long id, Long brandId, Long categoryId, String customerType,
            int discountPercent, int maxDiscountPercent) {
        return StoreDiscountRule.builder()
                .id(id)
                .storeId(1L)
                .brandId(brandId)
                .categoryId(categoryId)
                .customerType(customerType)
                .discountPercent(BigDecimal.valueOf(discountPercent))
                .maxDiscountPercent(BigDecimal.valueOf(maxDiscountPercent))
                .isActive(true)
                .build();
    }

    private Brand brand(Long id) {
        Brand brand = new Brand();
        brand.setId(id);
        brand.setStoreId(1L);
        brand.setName("Test brand");
        return brand;
    }

    private Category category(Long id, Category parent) {
        Category category = new Category();
        category.setId(id);
        category.setStoreId(1L);
        category.setName("Test category " + id);
        category.setParent(parent);
        return category;
    }
}
