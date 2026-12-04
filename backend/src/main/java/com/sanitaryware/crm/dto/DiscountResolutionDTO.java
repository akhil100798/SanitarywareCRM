package com.sanitaryware.crm.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DiscountResolutionDTO {
    private BigDecimal discountPercent;
    private BigDecimal maxDiscountPercent;
    private String matchedScope;
    private Long ruleId;
}
