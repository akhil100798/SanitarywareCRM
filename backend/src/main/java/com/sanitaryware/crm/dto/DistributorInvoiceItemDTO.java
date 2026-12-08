package com.sanitaryware.crm.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DistributorInvoiceItemDTO {
    private Long id;
    private Long productId;
    private String matchedSku;
    private String matchedProductName;
    private String matchMethod;
    private Boolean matched;
    private Boolean currentlyDealt;
    private Integer currentStock;
    private String sku;
    private String hsnCode;
    private String productName;
    private Integer quantity;
    private BigDecimal unitRate;
    private BigDecimal mrp;
    private BigDecimal storeDiscountPercentage;
    private BigDecimal secondaryDiscountPercentage;
    private BigDecimal netUnitCost;
    private BigDecimal gstRate;
    private BigDecimal lineTotal;
    private Boolean createIfMissing;
}
