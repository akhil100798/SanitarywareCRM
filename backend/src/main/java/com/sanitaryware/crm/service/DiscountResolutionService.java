package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.DiscountResolutionDTO;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.StoreDiscountRule;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.repository.CustomerRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.StoreDiscountRuleRepository;
import com.sanitaryware.crm.security.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DiscountResolutionService {
    public static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final StoreDiscountRuleRepository ruleRepository;
    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;

    public DiscountResolutionDTO resolve(Long productId, Long customerId, LocalDate asOfDate) {
        return resolve(TenantContext.requireStoreId(), productId, customerId, asOfDate);
    }

    public DiscountResolutionDTO resolve(Long storeId, Long productId, Long customerId, LocalDate asOfDate) {
        Product product = productRepository.findByIdAndStoreId(productId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        Customer customer = customerId == null ? null : customerRepository.findByIdAndStoreId(customerId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + customerId));

        LocalDate effectiveDate = asOfDate == null ? LocalDate.now() : asOfDate;
        Set<Long> categoryIds = categoryLineage(product.getCategory(), storeId);
        String customerType = customer == null || customer.getCustomerType() == null
                ? null
                : customer.getCustomerType().name();

        List<StoreDiscountRule> activeRules = ruleRepository.findByStoreIdAndIsActiveTrue(storeId).stream()
                .filter(rule -> (rule.getEffectiveFrom() == null || !rule.getEffectiveFrom().isAfter(effectiveDate))
                        && (rule.getEffectiveTo() == null || !rule.getEffectiveTo().isBefore(effectiveDate)))
                .toList();

        List<RuleMatch> matches = new ArrayList<>();
        for (StoreDiscountRule rule : activeRules) {
            Long brandId = product.getBrand() == null ? null : product.getBrand().getId();
            RuleMatch match = match(rule, brandId, categoryIds, customerType);
            if (match != null) matches.add(match);
        }

        return matches.stream()
                .min(RuleMatch.PRECEDENCE)
                .map(match -> response(match.rule(), match.scope()))
                .orElseGet(() -> new DiscountResolutionDTO(ZERO, ZERO, "NONE", null));
    }

    public List<DiscountCapOverride> validateDiscounts(
            Long storeId,
            Long customerId,
            LocalDate asOfDate,
            List<DiscountLine> lines,
            User actor) {
        List<DiscountCapOverride> overrides = new ArrayList<>();
        if (lines == null) return overrides;

        for (DiscountLine line : lines) {
            BigDecimal requested = line.discountPercent() == null ? ZERO : line.discountPercent();
            DiscountResolutionDTO resolved = resolve(storeId, line.productId(), customerId, asOfDate);
            if (requested.compareTo(resolved.getMaxDiscountPercent()) <= 0) continue;

            String message = "Discount " + requested.stripTrailingZeros().toPlainString()
                    + "% exceeds the allowed maximum "
                    + resolved.getMaxDiscountPercent().stripTrailingZeros().toPlainString()
                    + "% for product " + line.productId();
            if (actor == null || (actor.getRole() != User.UserRole.ADMIN && actor.getRole() != User.UserRole.MANAGER)) {
                throw new BusinessValidationException(message);
            }
            overrides.add(new DiscountCapOverride(line.productId(), requested,
                    resolved.getMaxDiscountPercent(), resolved.getRuleId()));
        }
        return overrides;
    }

    public void auditOverrides(AuditService auditService, String entityType, Long entityId,
            List<DiscountCapOverride> overrides) {
        if (overrides == null || overrides.isEmpty()) return;
        String details = overrides.stream()
                .map(override -> "product=" + override.productId()
                        + ", requested=" + override.requestedPercent().stripTrailingZeros().toPlainString()
                        + "%, maximum=" + override.maxPercent().stripTrailingZeros().toPlainString()
                        + "%, rule=" + override.ruleId())
                .collect(Collectors.joining("; "));
        auditService.logEvent("DISCOUNT_OVERRIDE", entityType, entityId, details);
    }

    private Set<Long> categoryLineage(Category category, Long storeId) {
        Set<Long> categoryIds = new java.util.LinkedHashSet<>();
        Category cursor = category;
        while (cursor != null && Objects.equals(cursor.getStoreId(), storeId) && categoryIds.add(cursor.getId())) {
            cursor = cursor.getParent();
        }
        return categoryIds;
    }

    private RuleMatch match(StoreDiscountRule rule, Long brandId, Set<Long> categoryIds, String customerType) {
        Long ruleBrand = rule.getBrandId();
        Long ruleCategory = rule.getCategoryId();
        String ruleCustomerType = rule.getCustomerType();

        if (ruleBrand != null && ruleCategory != null && ruleCustomerType != null
                && Objects.equals(ruleBrand, brandId)
                && Objects.equals(ruleCategory, categoryIds.stream().findFirst().orElse(null))
                && Objects.equals(ruleCustomerType, customerType)) {
            return new RuleMatch(rule, "BRAND_CATEGORY_CUSTOMER_TYPE", 1, 0);
        }
        if (ruleBrand != null && ruleCategory != null && ruleCustomerType == null
                && Objects.equals(ruleBrand, brandId)
                && Objects.equals(ruleCategory, categoryIds.stream().findFirst().orElse(null))) {
            return new RuleMatch(rule, "BRAND_CATEGORY", 2, 0);
        }
        if (ruleBrand == null && ruleCategory != null && ruleCustomerType == null
                && categoryIds.contains(ruleCategory)) {
            return new RuleMatch(rule, "CATEGORY", 3, indexOf(categoryIds, ruleCategory));
        }
        if (ruleBrand != null && ruleCategory == null && ruleCustomerType == null
                && Objects.equals(ruleBrand, brandId)) {
            return new RuleMatch(rule, "BRAND", 4, 0);
        }
        return null;
    }

    private int indexOf(Set<Long> values, Long value) {
        int index = 0;
        for (Long candidate : values) {
            if (Objects.equals(candidate, value)) return index;
            index++;
        }
        return Integer.MAX_VALUE;
    }

    private DiscountResolutionDTO response(StoreDiscountRule rule, String scope) {
        return new DiscountResolutionDTO(rule.getDiscountPercent(), rule.getMaxDiscountPercent(), scope, rule.getId());
    }

    private record RuleMatch(StoreDiscountRule rule, String scope, int tier, int categoryDistance) {
        private static final Comparator<RuleMatch> PRECEDENCE = Comparator
                .comparingInt(RuleMatch::tier)
                .thenComparingInt(RuleMatch::categoryDistance)
                .thenComparing(match -> match.rule().getEffectiveFrom(), Comparator.nullsFirst(Comparator.reverseOrder()))
                .thenComparing(match -> match.rule().getId(), Comparator.nullsLast(Comparator.reverseOrder()));
    }

    public record DiscountLine(Long productId, BigDecimal discountPercent) { }

    public record DiscountCapOverride(Long productId, BigDecimal requestedPercent, BigDecimal maxPercent, Long ruleId) { }
}
