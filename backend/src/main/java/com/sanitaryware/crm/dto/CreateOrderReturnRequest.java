package com.sanitaryware.crm.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateOrderReturnRequest {

    private LocalDate returnDate;

    @Size(max = 500, message = "Reason cannot exceed 500 characters")
    private String reason;

    private String refundMethod;

    private Boolean restock = true;

    @Size(max = 2000, message = "Notes cannot exceed 2000 characters")
    private String notes;

    @NotEmpty(message = "At least one return item is required")
    @Valid
    private List<ReturnItemRequest> items;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReturnItemRequest {
        @NotNull(message = "orderItemId is required")
        private Long orderItemId;

        @NotNull(message = "quantity is required")
        @Min(value = 1, message = "Return quantity must be at least 1")
        private Integer quantity;
    }
}
