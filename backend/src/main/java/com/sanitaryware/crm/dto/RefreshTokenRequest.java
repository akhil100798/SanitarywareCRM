package com.sanitaryware.crm.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RefreshTokenRequest {
    @Size(max = 256, message = "Refresh token is invalid")
    private String refreshToken;
}
