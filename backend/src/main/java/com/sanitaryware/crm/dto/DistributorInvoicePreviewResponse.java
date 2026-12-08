package com.sanitaryware.crm.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DistributorInvoicePreviewResponse {
    private Long brandId;
    private String brandName;
    private Long distributorId;
    private String supplierName;
    private String supplierGstin;
    private String invoiceNumber;
    private LocalDate invoiceDate;
    private String fileName;
    private String fileSha256;
    private Integer pageCount;
    private Integer totalParsedLines;
    private Integer matchedLinesCount;
    private Integer unmatchedLinesCount;
    private Integer totalQuantity;
    private BigDecimal grossAmount;
    private BigDecimal storeDiscountPercentage;
    private BigDecimal storeDiscountAmount;
    private BigDecimal netAmount;
    private List<DistributorInvoiceItemDTO> items;
    private List<String> warnings;
}
