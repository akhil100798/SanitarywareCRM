package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.DiscountResolutionDTO;
import com.sanitaryware.crm.dto.StoreDiscountRuleDTO;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.StoreDiscountRule;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.exception.ConflictException;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.StoreDiscountRuleRepository;
import com.sanitaryware.crm.security.TenantContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class StoreDiscountRuleServiceImpl implements StoreDiscountRuleService {
    private static final Set<String> CUSTOMER_TYPES = java.util.Arrays.stream(Customer.CustomerType.values())
            .map(Enum::name).collect(Collectors.toUnmodifiableSet());

    private final StoreDiscountRuleRepository ruleRepository;
    private final BrandRepository brandRepository;
    private final CategoryRepository categoryRepository;
    private final DiscountResolutionService discountResolutionService;

    @Override
    @Transactional(readOnly = true)
    public List<StoreDiscountRuleDTO> getRules() {
        Long storeId = TenantContext.requireStoreId();
        return ruleRepository.findByStoreIdOrderByIdDesc(storeId).stream().map(this::toDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public StoreDiscountRuleDTO getRule(Long id) {
        Long storeId = TenantContext.requireStoreId();
        return ruleRepository.findByIdAndStoreId(id, storeId)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Discount rule not found with id: " + id));
    }

    @Override
    public StoreDiscountRuleDTO create(StoreDiscountRuleDTO request) {
        Long storeId = TenantContext.requireStoreId();
        validate(request, storeId);
        ensureNoOverlappingRule(request, storeId, null);
        StoreDiscountRule rule = fromDto(request);
        rule.setId(null);
        rule.setStoreId(storeId);
        return toDto(ruleRepository.save(rule));
    }

    @Override
    public StoreDiscountRuleDTO update(Long id, StoreDiscountRuleDTO request) {
        Long storeId = TenantContext.requireStoreId();
        StoreDiscountRule rule = ruleRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Discount rule not found with id: " + id));
        validate(request, storeId);
        ensureNoOverlappingRule(request, storeId, id);
        rule.setBrandId(request.getBrandId());
        rule.setCategoryId(request.getCategoryId());
        rule.setCustomerType(normalizeCustomerType(request.getCustomerType()));
        rule.setDiscountPercent(request.getDiscountPercent());
        rule.setMaxDiscountPercent(request.getMaxDiscountPercent());
        rule.setEffectiveFrom(request.getEffectiveFrom());
        rule.setEffectiveTo(request.getEffectiveTo());
        rule.setIsActive(request.getIsActive() == null || request.getIsActive());
        rule.setNotes(request.getNotes());
        return toDto(ruleRepository.save(rule));
    }

    @Override
    public void delete(Long id) {
        Long storeId = TenantContext.requireStoreId();
        StoreDiscountRule rule = ruleRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Discount rule not found with id: " + id));
        ruleRepository.delete(rule);
    }

    @Override
    @Transactional(readOnly = true)
    public DiscountResolutionDTO resolve(Long productId, Long customerId, LocalDate asOfDate) {
        return discountResolutionService.resolve(TenantContext.requireStoreId(), productId, customerId, asOfDate);
    }

    private void validate(StoreDiscountRuleDTO request, Long storeId) {
        if (request.getBrandId() != null && brandRepository.findByIdAndStoreId(request.getBrandId(), storeId).isEmpty()) {
            throw new ResourceNotFoundException("Brand not found in the current store");
        }
        if (request.getCategoryId() != null && categoryRepository.findByIdAndStoreId(request.getCategoryId(), storeId).isEmpty()) {
            throw new ResourceNotFoundException("Category not found in the current store");
        }
        String customerType = normalizeCustomerType(request.getCustomerType());
        boolean brand = request.getBrandId() != null;
        boolean category = request.getCategoryId() != null;
        if ((!brand && !category) || (customerType != null && (!brand || !category))) {
            throw new BusinessValidationException("Discount rules must target a brand, category, brand+category, or brand+category+customer type");
        }
        if (request.getDiscountPercent() == null || request.getMaxDiscountPercent() == null
                || request.getDiscountPercent().signum() < 0
                || request.getMaxDiscountPercent().compareTo(new java.math.BigDecimal("100")) > 0
                || request.getDiscountPercent().compareTo(request.getMaxDiscountPercent()) > 0) {
            throw new BusinessValidationException("Discount percentages must satisfy 0 <= discount <= maximum <= 100");
        }
        if (request.getEffectiveFrom() != null && request.getEffectiveTo() != null
                && request.getEffectiveTo().isBefore(request.getEffectiveFrom())) {
            throw new BusinessValidationException("Effective-to date must be on or after effective-from date");
        }
    }

    private void ensureNoOverlappingRule(StoreDiscountRuleDTO request, Long storeId, Long excludeId) {
        if (request.getIsActive() != null && !request.getIsActive()) return;
        String customerType = normalizeCustomerType(request.getCustomerType());
        ruleRepository.findOverlappingActiveRule(storeId, request.getBrandId(), request.getCategoryId(), customerType,
                        request.getEffectiveFrom(), request.getEffectiveTo(), excludeId)
                .ifPresent(existing -> {
                    throw new ConflictException("An active discount rule with the same scope already overlaps these effective dates");
                });
    }

    private String normalizeCustomerType(String customerType) {
        if (customerType == null || customerType.isBlank()) return null;
        String normalized = customerType.trim().toUpperCase(Locale.ROOT);
        if (!CUSTOMER_TYPES.contains(normalized)) {
            throw new BusinessValidationException("Customer type must be one of: " + String.join(", ", CUSTOMER_TYPES));
        }
        return normalized;
    }

    private StoreDiscountRule fromDto(StoreDiscountRuleDTO dto) {
        return StoreDiscountRule.builder()
                .brandId(dto.getBrandId())
                .categoryId(dto.getCategoryId())
                .customerType(normalizeCustomerType(dto.getCustomerType()))
                .discountPercent(dto.getDiscountPercent())
                .maxDiscountPercent(dto.getMaxDiscountPercent())
                .effectiveFrom(dto.getEffectiveFrom())
                .effectiveTo(dto.getEffectiveTo())
                .isActive(dto.getIsActive() == null || dto.getIsActive())
                .notes(dto.getNotes())
                .build();
    }

    private StoreDiscountRuleDTO toDto(StoreDiscountRule rule) {
        return new StoreDiscountRuleDTO(rule.getId(), rule.getStoreId(), rule.getBrandId(), rule.getCategoryId(),
                rule.getCustomerType(), rule.getDiscountPercent(), rule.getMaxDiscountPercent(),
                rule.getEffectiveFrom(), rule.getEffectiveTo(), rule.getIsActive(), rule.getNotes());
    }
}
