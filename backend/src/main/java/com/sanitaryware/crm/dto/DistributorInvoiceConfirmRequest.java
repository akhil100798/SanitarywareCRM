package com.sanitaryware.crm.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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
public class DistributorInvoiceConfirmRequest {

    @NotNull(message = "Brand ID is required")
    private Long brandId;

    private Long distributorId;
    private String supplierName;
    private String invoiceNumber;
    private LocalDate invoiceDate;
    private String fileName;
    private String fileSha256;
    private BigDecimal storeDiscountPercentage;
    private String notes;

    @NotEmpty(message = "At least one invoice item is required to update stock")
    @Valid
    private List<ConfirmLine> items;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ConfirmLine {
        private Long productId;
        private String sku;
        private String hsnCode;

        @NotBlank(message = "Product name is required")
        private String productName;

        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        private Integer quantity;

        @DecimalMin(value = "0.0", inclusive = true)
        private BigDecimal unitRate;

        @DecimalMin(value = "0.0", inclusive = true)
        @DecimalMax(value = "100.0", inclusive = true)
        private BigDecimal storeDiscountPercentage;

        @DecimalMin(value = "0.0", inclusive = true)
        @DecimalMax(value = "100.0", inclusive = true)
        private BigDecimal secondaryDiscountPercentage;

        @DecimalMin(value = "0.0", inclusive = true)
        private BigDecimal netUnitCost;

        @DecimalMin(value = "0.0", inclusive = true)
        @DecimalMax(value = "100.0", inclusive = true)
        private BigDecimal gstRate;

        @DecimalMin(value = "0.0", inclusive = true)
        private BigDecimal lineTotal;

        private Boolean createIfMissing;
    }
}
