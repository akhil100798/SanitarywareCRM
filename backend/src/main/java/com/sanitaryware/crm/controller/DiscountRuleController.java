package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.dto.DiscountResolutionDTO;
import com.sanitaryware.crm.dto.StoreDiscountRuleDTO;
import com.sanitaryware.crm.service.StoreDiscountRuleService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/discount-rules")
@RequiredArgsConstructor
public class DiscountRuleController {
    private final StoreDiscountRuleService discountRuleService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<List<StoreDiscountRuleDTO>> getRules() {
        return ResponseEntity.ok(discountRuleService.getRules());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<StoreDiscountRuleDTO> getRule(@PathVariable Long id) {
        return ResponseEntity.ok(discountRuleService.getRule(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<StoreDiscountRuleDTO> create(@RequestBody @Valid StoreDiscountRuleDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(discountRuleService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<StoreDiscountRuleDTO> update(@PathVariable Long id, @RequestBody @Valid StoreDiscountRuleDTO request) {
        return ResponseEntity.ok(discountRuleService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        discountRuleService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/resolve")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<DiscountResolutionDTO> resolve(
            @RequestParam Long productId,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) LocalDate asOfDate) {
        return ResponseEntity.ok(discountRuleService.resolve(productId, customerId, asOfDate));
    }
}
