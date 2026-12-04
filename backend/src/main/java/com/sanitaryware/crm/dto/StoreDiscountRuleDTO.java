package com.sanitaryware.crm.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StoreDiscountRuleDTO {
    private Long id;
    private Long storeId;
    private Long brandId;
    private Long categoryId;
    private String customerType;

    @NotNull(message = "Discount percent is required")
    @DecimalMin(value = "0.00", message = "Discount percent cannot be negative")
    @DecimalMax(value = "100.00", message = "Discount percent cannot exceed 100")
    private BigDecimal discountPercent;

    @NotNull(message = "Maximum discount percent is required")
    @DecimalMin(value = "0.00", message = "Maximum discount percent cannot be negative")
    @DecimalMax(value = "100.00", message = "Maximum discount percent cannot exceed 100")
    private BigDecimal maxDiscountPercent;

    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private Boolean isActive;
    private String notes;
}
