package com.sanitaryware.crm.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.entity.PasswordResetToken;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.PasswordResetTokenRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.LoginRateLimiter;
import com.sanitaryware.crm.security.RefreshTokenService;
import com.sanitaryware.crm.security.TokenHashUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

/**
 * Manages self-service password reset tokens backed by Flyway V18 password_reset_tokens.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PasswordResetService {

    private static final int RESET_TOKEN_TTL_MINUTES = 30;

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final LoginRateLimiter loginRateLimiter;
    private final AuditService auditService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.sanitaryware.crm.security.CustomUserDetailsService customUserDetailsService;

    @Autowired(required = false)
    private NotificationService notificationService;

    @Value("${app.frontend.base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Value("${app.portal.base-url:http://localhost:5173}")
    private String portalBaseUrlFallback;

    @Value("${resend.api-key:}")
    private String resendApiKey;

    @Value("${resend.from-email:noreply@sanitaryware-crm.local}")
    private String resendFromEmail;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Transactional
    public void requestPasswordReset(String rawEmail, String clientIp) {
        String normalizedEmail = rawEmail == null ? "" : rawEmail.trim().toLowerCase();
        String rateKey = "pwd-reset:" + (clientIp == null ? "unknown" : clientIp) + ":" + normalizedEmail;
        loginRateLimiter.checkAllowed(rateKey);
        loginRateLimiter.recordFailure(rateKey);

        Optional<User> userOpt = userRepository.findByEmail(normalizedEmail);
        if (userOpt.isEmpty() || !Boolean.TRUE.equals(userOpt.get().getIsActive())) {
            // Return uniformly without revealing account existence.
            return;
        }

        User user = userOpt.get();
        resetTokenRepository.invalidateActiveTokensForUser(user.getId());

        String rawToken = TokenHashUtil.generateOpaqueToken(32);
        String hashedToken = TokenHashUtil.sha256Hex(rawToken);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        PasswordResetToken resetToken = new PasswordResetToken();
        resetToken.setUser(user);
        resetToken.setToken(hashedToken);
        resetToken.setCreatedAt(now);
        resetToken.setExpiryDate(now.plusMinutes(RESET_TOKEN_TTL_MINUTES));
        resetToken.setIsUsed(false);
        resetTokenRepository.save(resetToken);

        String resetUrl = resolveBaseUrl() + "/reset-password?token="
                + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        dispatchResetEmail(user.getEmail(), user.getFullName(), resetUrl);
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword, String clientIp) {
        String rateKey = "pwd-confirm:" + (clientIp == null ? "unknown" : clientIp);
        loginRateLimiter.checkAllowed(rateKey);

        if (rawToken == null || rawToken.isBlank() || newPassword == null || newPassword.contains("\0")) {
            loginRateLimiter.recordFailure(rateKey);
            throw new IllegalArgumentException("Invalid or expired password reset token");
        }

        String candidateHash = TokenHashUtil.sha256Hex(rawToken);
        PasswordResetToken resetToken = resetTokenRepository.findByToken(candidateHash)
                .orElse(null);

        if (resetToken == null
                || !TokenHashUtil.constantTimeEqualsHex(resetToken.getToken(), candidateHash)
                || Boolean.TRUE.equals(resetToken.getIsUsed())
                || !resetToken.getExpiryDate().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            loginRateLimiter.recordFailure(rateKey);
            throw new IllegalArgumentException("Invalid or expired password reset token");
        }

        User user = resetToken.getUser();
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            throw new IllegalArgumentException("Account is deactivated");
        }

        resetToken.setIsUsed(true);
        resetTokenRepository.save(resetToken);

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        if (customUserDetailsService != null) {
            customUserDetailsService.evictUser(user.getUsername());
        }
        refreshTokenService.revokeAllForUser(user.getId());
        loginRateLimiter.reset(rateKey);

        auditService.logEvent("PASSWORD_RESET", "USER", user.getId(),
                "Completed self-service password reset for " + user.getUsername());
    }

    private String resolveBaseUrl() {
        String candidate = (frontendBaseUrl != null && !frontendBaseUrl.isBlank())
                ? frontendBaseUrl
                : portalBaseUrlFallback;
        String safe = (candidate == null || candidate.isBlank()) ? "http://localhost:5173" : candidate.trim();
        return safe.replaceAll("/+$", "");
    }

    private void dispatchResetEmail(String recipientEmail, String fullName, String resetUrl) {
        String subject = "Sanitaryware CRM — Password Reset Instructions";
        String body = String.format(
                "Hello %s,\n\nWe received a request to reset your Sanitaryware CRM password.\n"
                        + "Use the link below within %d minutes:\n%s\n\n"
                        + "If you did not request this change, you can safely ignore this message.",
                fullName != null ? fullName : "User",
                RESET_TOKEN_TTL_MINUTES,
                resetUrl
        );

        if (resendApiKey != null && !resendApiKey.isBlank()) {
            try {
                String payload = objectMapper.writeValueAsString(Map.of(
                        "from", resendFromEmail,
                        "to", new String[]{recipientEmail},
                        "subject", subject,
                        "text", body
                ));
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create("https://api.resend.com/emails"))
                        .timeout(Duration.ofSeconds(15))
                        .header("Authorization", "Bearer " + resendApiKey.trim())
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(payload))
                        .build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    log.info("Password reset email dispatched via Resend to {}", recipientEmail);
                    return;
                }
                log.warn("Resend email dispatch returned status={}; falling back to NotificationService", response.statusCode());
            } catch (Exception ex) {
                log.warn("Resend email dispatch failed cleanly: {}", ex.getMessage());
            }
        }

        if (notificationService != null) {
            notificationService.sendEmail(recipientEmail, subject, body);
        } else {
            log.info("Password reset requested for {} (no mail provider configured in test context)", recipientEmail);
        }
    }
}
