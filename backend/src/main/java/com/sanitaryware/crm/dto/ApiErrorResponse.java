package com.sanitaryware.crm.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.MDC;

import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiErrorResponse(
        int status,
        String error,
        String message,
        Map<String, String> validationErrors,
        String requestId
) {
    public ApiErrorResponse(int status, String error, String message) {
        this(status, error, message, null, currentRequestId());
    }

    public ApiErrorResponse(int status, String error, String message, Map<String, String> validationErrors) {
        this(status, error, message, validationErrors, currentRequestId());
    }

    private static String currentRequestId() {
        String id = MDC.get("requestId");
        return (id != null && !id.isBlank()) ? id : null;
    }
}
