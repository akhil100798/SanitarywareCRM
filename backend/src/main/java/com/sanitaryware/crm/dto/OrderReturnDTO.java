package com.sanitaryware.crm.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderReturnDTO {
    private Long id;
    private Long orderId;
    private String orderNumber;
    private String returnNumber;
    private LocalDate returnDate;
    private String reason;
    private BigDecimal returnedSubtotal;
    private BigDecimal returnedTaxAmount;
    private BigDecimal returnedDiscountAmount;
    private BigDecimal returnedTotal;
    private BigDecimal refundAmount;
    private String refundMethod;
    private Boolean restocked;
    private String notes;
    private String createdByName;
    private LocalDateTime createdAt;
    private BigDecimal adjustedOrderTotal;
    private BigDecimal adjustedPaidAmount;
    private BigDecimal adjustedBalanceAmount;
    private String adjustedPaymentStatus;
    private List<OrderReturnItemDTO> items;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderReturnItemDTO {
        private Long id;
        private Long orderItemId;
        private Long productId;
        private String productName;
        private String productSku;
        private Integer quantity;
        private BigDecimal unitPrice;
        private BigDecimal discountPercentage;
        private BigDecimal lineTotal;
    }
}
