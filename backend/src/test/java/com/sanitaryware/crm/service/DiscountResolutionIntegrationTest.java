package com.sanitaryware.crm.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sanitaryware.crm.dto.DiscountResolutionDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.StoreDiscountRule;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.CustomerRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.StoreDiscountRuleRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("qa")
@Transactional
class DiscountResolutionIntegrationTest {
    @Autowired private DiscountResolutionService discountResolutionService;
    @Autowired private StoreDiscountRuleRepository ruleRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private BrandRepository brandRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private CustomerRepository customerRepository;

    @Test
    void resolvesParentCategoryDateWindowAndRejectsSalesOverCapAgainstH2() {
        Long storeId = 1L;
        Brand brand = new Brand();
        brand.setStoreId(storeId);
        brand.setName("Discount integration brand");
        brand = brandRepository.saveAndFlush(brand);

        Category parent = new Category();
        parent.setStoreId(storeId);
        parent.setName("Discount parent " + System.nanoTime());
        parent = categoryRepository.saveAndFlush(parent);
        Category child = new Category();
        child.setStoreId(storeId);
        child.setName("Discount child " + System.nanoTime());
        child.setParent(parent);
        child = categoryRepository.saveAndFlush(child);

        Product product = new Product();
        product.setStoreId(storeId);
        product.setSku("DISCOUNT-" + System.nanoTime());
        product.setName("Discount integration product");
        product.setBrand(brand);
        product.setCategory(child);
        product.setMrp(new BigDecimal("100.00"));
        product.setSellingPrice(new BigDecimal("90.00"));
        product.setStockQuantity(10);
        product = productRepository.saveAndFlush(product);
        Long productId = product.getId();

        Customer customer = new Customer();
        customer.setStoreId(storeId);
        customer.setName("Discount integration customer");
        customer.setPhoneNumber("9" + String.valueOf(System.nanoTime()).replace("-", "").substring(0, 9));
        customer.setCustomerType(Customer.CustomerType.WHOLESALE);
        customer = customerRepository.saveAndFlush(customer);
        Long customerId = customer.getId();

        StoreDiscountRule categoryRule = rule(storeId, null, parent.getId(), null, "6.00", "9.00");
        categoryRule.setEffectiveFrom(LocalDate.of(2026, 1, 1));
        categoryRule.setEffectiveTo(LocalDate.of(2026, 12, 31));
        ruleRepository.saveAndFlush(categoryRule);
        StoreDiscountRule brandRule = rule(storeId, brand.getId(), null, null, "2.00", "4.00");
        ruleRepository.saveAndFlush(brandRule);

        DiscountResolutionDTO active = discountResolutionService.resolve(storeId, product.getId(), customer.getId(), LocalDate.of(2026, 12, 31));
        assertEquals("CATEGORY", active.getMatchedScope());
        assertEquals(categoryRule.getId(), active.getRuleId());

        DiscountResolutionDTO outsideDate = discountResolutionService.resolve(storeId, product.getId(), customer.getId(), LocalDate.of(2027, 1, 1));
        assertEquals("BRAND", outsideDate.getMatchedScope());
        assertEquals(brandRule.getId(), outsideDate.getRuleId());

        User sales = new User();
        sales.setRole(User.UserRole.SALES);
        var overCap = List.of(new DiscountResolutionService.DiscountLine(productId, new BigDecimal("9.01")));
        assertThrows(BusinessValidationException.class, () -> discountResolutionService.validateDiscounts(
                storeId, customerId, LocalDate.of(2026, 6, 1), overCap, sales));
    }

    private StoreDiscountRule rule(Long storeId, Long brandId, Long categoryId, String customerType,
            String discount, String maxDiscount) {
        return StoreDiscountRule.builder()
                .storeId(storeId)
                .brandId(brandId)
                .categoryId(categoryId)
                .customerType(customerType)
                .discountPercent(new BigDecimal(discount))
                .maxDiscountPercent(new BigDecimal(maxDiscount))
                .isActive(true)
                .build();
    }
}
