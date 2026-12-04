package com.sanitaryware.crm.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class UpdateStoreStatusRequest {

    @NotNull(message = "Active flag is required")
    private Boolean active;
}
