package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.dto.QuotationDTO;
import com.sanitaryware.crm.security.PortalRateLimiter;
import com.sanitaryware.crm.service.QuotationService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/portal")
@RequiredArgsConstructor
public class CustomerPortalController {

    private final QuotationService quotationService;
    private final PortalRateLimiter portalRateLimiter;

    @Value("${security.portal-rate-limit.trusted-proxies:}")
    private String trustedProxiesConfig;

    @GetMapping("/quotations/{token}")
    public ResponseEntity<QuotationDTO> getQuotationByToken(@PathVariable String token, HttpServletRequest request) {
        portalRateLimiter.checkAllowed(resolveClientIp(request));
        return ResponseEntity.ok(quotationService.getQuotationByShareToken(token));
    }

    @GetMapping("/quotations/{token}/pdf")
    public ResponseEntity<byte[]> getQuotationPdfByToken(@PathVariable String token, HttpServletRequest request) {
        portalRateLimiter.checkAllowed(resolveClientIp(request));
        QuotationDTO quotation = quotationService.getQuotationByShareToken(token);
        byte[] pdf = quotationService.getQuotationPdfByShareToken(token);
        String filename = "quotation-" + (quotation != null ? quotation.getQuotationNumber() : token) + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(pdf);
    }

    @PostMapping("/quotations/{token}/accept")
    public ResponseEntity<QuotationDTO> acceptQuotationByToken(@PathVariable String token, HttpServletRequest request) {
        portalRateLimiter.checkAllowed(resolveClientIp(request));
        return ResponseEntity.ok(quotationService.acceptQuotationByShareToken(token));
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return "unknown";
        }
        if (isTrustedProxy(remoteAddr)) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                String forwardedIp = xff.split(",")[0].trim();
                if (!forwardedIp.isEmpty()) {
                    return forwardedIp;
                }
            }
        }
        return remoteAddr;
    }

    private boolean isTrustedProxy(String remoteAddr) {
        if (trustedProxiesConfig == null || trustedProxiesConfig.isBlank()) {
            return false;
        }
        Set<String> trustedProxies = Arrays.stream(trustedProxiesConfig.split(","))
                .map(String::trim)
                .filter(entry -> !entry.isEmpty())
                .collect(Collectors.toSet());
        return trustedProxies.contains(remoteAddr);
    }
}
