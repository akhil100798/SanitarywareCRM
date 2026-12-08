package com.sanitaryware.crm.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DistributorInvoiceDTO {
    private Long id;
    private Long brandId;
    private String brandName;
    private Long distributorId;
    private String distributorName;
    private String supplierName;
    private String invoiceNumber;
    private LocalDate invoiceDate;
    private String fileName;
    private Integer totalItems;
    private Integer totalQuantity;
    private BigDecimal grossAmount;
    private BigDecimal storeDiscountPercentage;
    private BigDecimal storeDiscountAmount;
    private BigDecimal netAmount;
    private String notes;
    private LocalDateTime createdAt;
    private List<DistributorInvoiceItemDTO> items;
}
