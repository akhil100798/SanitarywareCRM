package com.sanitaryware.crm.dto;

public record TotpSetupResponse(
        String secret,
        String otpauthUri,
        String issuer
) {}
