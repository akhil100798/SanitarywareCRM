package com.sanitaryware.crm.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreatePlatformStoreRequest {

    @NotBlank(message = "Store code is required")
    @Size(max = 50, message = "Store code must not exceed 50 characters")
    @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "Store code must contain only letters, numbers, hyphens, and underscores")
    private String code;

    @NotBlank(message = "Store name is required")
    @Size(max = 150, message = "Store name must not exceed 150 characters")
    private String name;

    @Size(max = 20, message = "GST number must not exceed 20 characters")
    private String gstNumber;

    @Email(message = "Contact email must be valid")
    @Size(max = 100, message = "Contact email must not exceed 100 characters")
    private String contactEmail;

    @Size(max = 20, message = "Contact phone must not exceed 20 characters")
    private String contactPhone;

    @Size(max = 10, message = "Currency symbol must not exceed 10 characters")
    private String currencySymbol;

    @NotBlank(message = "Owner username is required")
    @Size(min = 3, max = 50, message = "Owner username must be between 3 and 50 characters")
    private String ownerUsername;

    @NotBlank(message = "Owner email is required")
    @Email(message = "Owner email must be valid")
    @Size(max = 100, message = "Owner email must not exceed 100 characters")
    private String ownerEmail;

    @NotBlank(message = "Owner password is required")
    @Size(min = 8, max = 100, message = "Owner password must be between 8 and 100 characters")
    private String ownerPassword;

    @NotBlank(message = "Owner full name is required")
    @Size(max = 100, message = "Owner full name must not exceed 100 characters")
    private String ownerFullName;

    @Size(max = 15, message = "Owner phone number must not exceed 15 characters")
    private String ownerPhoneNumber;
}
