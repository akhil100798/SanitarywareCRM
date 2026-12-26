package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.dto.AuthResponse;
import com.sanitaryware.crm.dto.ForgotPasswordRequest;
import com.sanitaryware.crm.dto.LoginRequest;
import com.sanitaryware.crm.dto.MessageResponse;
import com.sanitaryware.crm.dto.RefreshTokenRequest;
import com.sanitaryware.crm.dto.RegisterRequest;
import com.sanitaryware.crm.dto.ResetPasswordRequest;
import com.sanitaryware.crm.dto.TotpCodeRequest;
import com.sanitaryware.crm.dto.TotpSetupResponse;
import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.BootstrapLockRepository;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.JwtTokenProvider;
import com.sanitaryware.crm.security.LoginRateLimiter;
import com.sanitaryware.crm.security.RefreshTokenService;
import com.sanitaryware.crm.security.TenantContext;
import com.sanitaryware.crm.security.TokenRevocationService;
import com.sanitaryware.crm.security.TotpService;
import com.sanitaryware.crm.service.AuditService;
import com.sanitaryware.crm.service.PasswordResetService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final BootstrapLockRepository bootstrapLockRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final TokenRevocationService tokenRevocationService;
    private final LoginRateLimiter loginRateLimiter;
    private final AuditService auditService;

    @Autowired(required = false)
    private RefreshTokenService refreshTokenService;

    @Autowired(required = false)
    private PasswordResetService passwordResetService;

    @Autowired(required = false)
    private TotpService totpService;

    @Autowired(required = false)
    private com.sanitaryware.crm.service.CrmMetricsService crmMetricsService;

    @Autowired(required = false)
    private StoreRepository storeRepository;

    @Autowired(required = false)
    private com.sanitaryware.crm.security.CustomUserDetailsService customUserDetailsService;

    @Value("${app.bootstrap.secret:}")
    private String bootstrapSecret;

    @Value("${app.auth.refresh-cookie-name:crm_refresh_token}")
    private String refreshCookieName = "crm_refresh_token";

    @Value("${app.auth.refresh-cookie-secure:true}")
    private boolean refreshCookieSecure = true;

    @Value("${app.auth.refresh-cookie-same-site:Lax}")
    private String refreshCookieSameSite = "Lax";

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        long loginStartedNs = System.nanoTime();
        String loginOutcome = "failure";
        try {
            if (request.getUsername() == null || request.getUsername().contains("\0")
                    || (request.getPassword() != null && request.getPassword().contains("\0"))) {
                return ResponseEntity.badRequest().body(new MessageResponse("Invalid characters in credentials"));
            }
            String cleanUsername = request.getUsername().trim().toLowerCase();
            String clientIp = httpRequest != null ? httpRequest.getRemoteAddr() : "unknown";
            String ipUserKey = clientIp + ":" + cleanUsername;
            String userKey = "user:" + cleanUsername;
            loginRateLimiter.checkAllowed(ipUserKey);
            loginRateLimiter.checkAllowed(userKey);
            try {
                log.info("Attempting login for user: {}", request.getUsername());
                Authentication authentication = authenticationManager.authenticate(
                        new UsernamePasswordAuthenticationToken(
                                request.getUsername(),
                                request.getPassword()
                        )
                );

                log.info("Authentication successful for: {}", request.getUsername());
                SecurityContextHolder.getContext().setAuthentication(authentication);

                User user = userRepository.findByUsername(request.getUsername())
                        .orElseThrow(() -> new RuntimeException("User not found after successful auth"));

                if (!Boolean.TRUE.equals(user.getIsActive())) {
                    log.warn("Login attempt for deactivated account: {}", request.getUsername());
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(new MessageResponse("Account is deactivated"));
                }

                Store userStore = findStoreForUser(user);
                if (isStoreSuspended(user, userStore)) {
                    SecurityContextHolder.clearContext();
                    log.warn("Login attempt for suspended store #{} by user: {}", user.getStoreId(), request.getUsername());
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(new MessageResponse("Store account is suspended"));
                }

                if (User.UserRole.ADMIN.equals(user.getRole())
                        && Boolean.TRUE.equals(user.getTotpEnabled())
                        && totpService != null) {
                    String suppliedCode = request.getTotpCode();
                    if (suppliedCode == null || suppliedCode.isBlank()) {
                        String challenge = jwtTokenProvider.generateTwoFactorChallengeToken(user.getUsername());
                        loginOutcome = "2fa_challenge";
                        return ResponseEntity.ok(AuthResponse.twoFactorChallenge(
                                challenge,
                                new AuthResponse.UserSummary(user.getId(), user.getUsername(), user.getEmail(),
                                        user.getFullName(), user.getPhoneNumber(), user.getRole().name(),
                                        user.getStoreId(), userStore != null ? userStore.getName() : null)
                        ));
                    }
                    if (!totpService.verifyCode(user.getTotpSecret(), suppliedCode)) {
                        loginRateLimiter.recordFailure(ipUserKey);
                        loginRateLimiter.recordFailure(userKey);
                        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                                .body(new MessageResponse("Invalid two-factor authentication code"));
                    }
                }

                loginRateLimiter.reset(ipUserKey);
                loginRateLimiter.reset(userKey);
                loginOutcome = "success";
                return buildAuthenticatedSessionResponse(user, httpRequest, userStore != null ? userStore.getName() : null);

            } catch (BadCredentialsException e) {
                loginRateLimiter.recordFailure(ipUserKey);
                loginRateLimiter.recordFailure(userKey);
                log.warn("Invalid login attempt for: {}", request.getUsername());
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(new MessageResponse("Invalid username or password"));
            } catch (org.springframework.security.authentication.DisabledException e) {
                log.warn("Login attempt for deactivated account: {}", request.getUsername());
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(new MessageResponse("Account is deactivated"));
            } catch (org.springframework.security.authentication.LockedException e) {
                log.warn("Login attempt for locked account: {}", request.getUsername());
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(new MessageResponse("Account is locked"));
            } catch (org.springframework.security.authentication.AccountStatusException e) {
                log.warn("Login attempt for inactive account: {}", request.getUsername());
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(new MessageResponse("Account is not active"));
            } catch (Exception e) {
                log.error("Unexpected error during login: ", e);
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(new MessageResponse("Login failed"));
            }
        } finally {
            if (crmMetricsService != null) {
                crmMetricsService.recordLogin(loginOutcome, System.nanoTime() - loginStartedNs);
            }
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@RequestBody(required = false) RefreshTokenRequest request,
                                     HttpServletRequest httpRequest) {
        if (refreshTokenService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new MessageResponse("Refresh service unavailable"));
        }
        String rawRefreshToken = extractRefreshCookie(httpRequest);
        if ((rawRefreshToken == null || rawRefreshToken.isBlank()) && request != null) {
            rawRefreshToken = request.getRefreshToken();
        }
        try {
            RefreshTokenService.RotationResult rotated = refreshTokenService.rotate(rawRefreshToken);
            User user = rotated.user();
            if (!Boolean.TRUE.equals(user.getIsActive())) {
                ResponseCookie cleared = buildRefreshCookie("", 0);
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .header(HttpHeaders.SET_COOKIE, cleared.toString())
                        .body(new MessageResponse("Account is deactivated"));
            }
            if (isStoreSuspended(user)) {
                ResponseCookie cleared = buildRefreshCookie("", 0);
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .header(HttpHeaders.SET_COOKIE, cleared.toString())
                        .body(new MessageResponse("Store account is suspended"));
            }
            String accessJwt = generateAccessToken(user);

            AuthResponse body = buildAuthResponse(accessJwt, user);
            if (isMobileClient(httpRequest)) {
                body.setRefreshToken(rotated.rawToken());
            }

            ResponseCookie cookie = buildRefreshCookie(rotated.rawToken(), rotated.ttlSeconds());
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, cookie.toString())
                    .body(body);
        } catch (ResponseStatusException ex) {
            ResponseCookie cleared = buildRefreshCookie("", 0);
            return ResponseEntity.status(ex.getStatusCode())
                    .header(HttpHeaders.SET_COOKIE, cleared.toString())
                    .body(new MessageResponse(ex.getReason() != null ? ex.getReason() : "Invalid refresh token"));
        }
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<MessageResponse> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request,
                                                          HttpServletRequest httpRequest) {
        String clientIp = httpRequest != null ? httpRequest.getRemoteAddr() : "unknown";
        passwordResetService.requestPasswordReset(request.getEmail(), clientIp);
        return ResponseEntity.ok(new MessageResponse(
                "If an account exists for this email, password reset instructions have been sent."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<MessageResponse> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
                                                         HttpServletRequest httpRequest) {
        String clientIp = httpRequest != null ? httpRequest.getRemoteAddr() : "unknown";
        passwordResetService.resetPassword(request.getToken(), request.getNewPassword(), clientIp);
        return ResponseEntity.ok(new MessageResponse(
                "Password reset successfully. You can now sign in with your new password."));
    }

    @PostMapping("/2fa/setup")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ResponseEntity<TotpSetupResponse> setupTwoFactor() {
        User user = getAuthenticatedUserEntity();
        String secret = totpService.generateSecret();
        user.setTotpSecret(secret);
        user.setTotpEnabled(false);
        userRepository.save(user);
        String uri = totpService.buildOtpAuthUri(user.getUsername(), secret);
        return ResponseEntity.ok(new TotpSetupResponse(secret, uri, totpService.getIssuer()));
    }

    @PostMapping("/2fa/enable")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ResponseEntity<MessageResponse> enableTwoFactor(@Valid @RequestBody TotpCodeRequest request) {
        User user = getAuthenticatedUserEntity();
        if (user.getTotpSecret() == null || user.getTotpSecret().isBlank()) {
            throw new IllegalArgumentException("Run 2FA setup before verifying and enabling 2FA");
        }
        if (!totpService.verifyCode(user.getTotpSecret(), request.getCode())) {
            throw new IllegalArgumentException("Invalid verification code");
        }
        user.setTotpEnabled(true);
        userRepository.save(user);
        auditService.logEvent("ENABLE_2FA", "USER", user.getId(),
                "Enabled TOTP two-factor authentication for " + user.getUsername());
        return ResponseEntity.ok(new MessageResponse("Two-factor authentication enabled successfully"));
    }

    @PostMapping("/2fa/disable")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ResponseEntity<MessageResponse> disableTwoFactor(@Valid @RequestBody TotpCodeRequest request) {
        User user = getAuthenticatedUserEntity();
        if (!Boolean.TRUE.equals(user.getTotpEnabled()) || user.getTotpSecret() == null) {
            throw new IllegalArgumentException("Two-factor authentication is not enabled");
        }
        if (!totpService.verifyCode(user.getTotpSecret(), request.getCode())) {
            throw new IllegalArgumentException("Invalid verification code");
        }
        user.setTotpEnabled(false);
        user.setTotpSecret(null);
        userRepository.save(user);
        auditService.logEvent("DISABLE_2FA", "USER", user.getId(),
                "Disabled TOTP two-factor authentication for " + user.getUsername());
        return ResponseEntity.ok(new MessageResponse("Two-factor authentication disabled"));
    }

    @PostMapping("/2fa/verify")
    public ResponseEntity<?> verifyTwoFactorChallenge(@Valid @RequestBody TotpCodeRequest request,
                                                      HttpServletRequest httpRequest) {
        if (request.getChallengeToken() == null || request.getChallengeToken().isBlank()) {
            return ResponseEntity.badRequest().body(new MessageResponse("Two-factor challenge token is required"));
        }
        String username;
        try {
            username = jwtTokenProvider.extractTwoFactorUsername(request.getChallengeToken());
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new MessageResponse("Two-factor challenge expired or invalid"));
        }

        String rateKey = "2fa:" + username.toLowerCase();
        loginRateLimiter.checkAllowed(rateKey);

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid challenge"));
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new MessageResponse("Account is deactivated"));
        }
        if (isStoreSuspended(user)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new MessageResponse("Store account is suspended"));
        }
        if (!Boolean.TRUE.equals(user.getTotpEnabled())
                || totpService == null
                || !totpService.verifyCode(user.getTotpSecret(), request.getCode())) {
            loginRateLimiter.recordFailure(rateKey);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new MessageResponse("Invalid two-factor authentication code"));
        }

        loginRateLimiter.reset(rateKey);
        return buildAuthenticatedSessionResponse(user, httpRequest);
    }

    @PostMapping("/register")
    @Transactional
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request,
                                      @RequestHeader(value = "X-Bootstrap-Secret", required = false) String suppliedBootstrapSecret) {
        log.info("Registering new user: {}", request.getUsername());
        if (request.getUsername() == null || request.getUsername().contains("\0")
                || (request.getEmail() != null && request.getEmail().contains("\0"))
                || (request.getPassword() != null && request.getPassword().contains("\0"))) {
            return ResponseEntity.badRequest().body(new MessageResponse("Invalid characters in registration"));
        }

        bootstrapLockRepository.findSingletonForUpdate()
                .orElseThrow(() -> new IllegalStateException(
                        "Bootstrap lock row is missing; apply database migrations"));
        boolean firstUser = userRepository.count() == 0;
        if (firstUser && bootstrapSecret != null && !bootstrapSecret.isBlank()
                && !matchesBootstrapSecret(bootstrapSecret, suppliedBootstrapSecret)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new MessageResponse("A valid bootstrap secret is required"));
        }
        if (!firstUser && !isCurrentUserAdminOrManager()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new MessageResponse("Only administrators and managers can register users"));
        }

        String normalizedUsername = request.getUsername().trim();
        String normalizedEmail = request.getEmail().trim().toLowerCase();

        if (userRepository.existsByUsernameIgnoreCase(normalizedUsername)) {
            log.warn("Username already exists: {}", request.getUsername());
            return ResponseEntity.badRequest()
                    .body(new MessageResponse("Username already exists"));
        }

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            log.warn("Email already exists: {}", request.getEmail());
            return ResponseEntity.badRequest()
                    .body(new MessageResponse("Email already exists"));
        }

        try {
            User user = new User();
            user.setUsername(normalizedUsername);
            user.setEmail(normalizedEmail);
            user.setPassword(passwordEncoder.encode(request.getPassword()));
            user.setFullName(request.getFullName().trim());
            user.setPhoneNumber(request.getPhoneNumber());
            user.setRole(firstUser ? User.UserRole.ADMIN : User.UserRole.SALES);
            user.setIsActive(true);
            user.setStoreId(resolveRegistrationStoreId(firstUser));

            User savedUser = userRepository.save(user);
            User effectiveUser = savedUser != null ? savedUser : user;
            log.info("User registered successfully: {}", request.getUsername());

            auditService.logEvent("REGISTER_USER", "USER", effectiveUser.getId(),
                    "Registered user " + effectiveUser.getUsername() + " with role " + effectiveUser.getRole());

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(new MessageResponse("User registered successfully"));
        } catch (Exception e) {
            log.error("Error during user registration: ", e);
            throw e;
        }
    }

    private ResponseEntity<?> buildAuthenticatedSessionResponse(User user, HttpServletRequest httpRequest) {
        return buildAuthenticatedSessionResponse(user, httpRequest, resolveStoreName(user.getStoreId()));
    }

    private ResponseEntity<?> buildAuthenticatedSessionResponse(User user, HttpServletRequest httpRequest, String storeName) {
        String jwt = generateAccessToken(user);
        log.info("JWT generated for: {}", user.getUsername());

        user.setLastLogin(LocalDateTime.now());
        userRepository.save(user);

        AuthResponse body = buildAuthResponse(jwt, user, storeName);

        if (refreshTokenService != null) {
            RefreshTokenService.RotationResult issued = refreshTokenService.issueInitialToken(user);
            if (isMobileClient(httpRequest)) {
                body.setRefreshToken(issued.rawToken());
            }
            ResponseCookie cookie = buildRefreshCookie(issued.rawToken(), issued.ttlSeconds());
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, cookie.toString())
                    .body(body);
        }

        return ResponseEntity.ok(body);
    }

    private String generateAccessToken(User user) {
        return user.getStoreId() != null
                ? jwtTokenProvider.generateToken(user.getUsername(), user.getRole().name(), user.getStoreId())
                : jwtTokenProvider.generateToken(user.getUsername(), user.getRole().name());
    }

    private AuthResponse buildAuthResponse(String token, User user) {
        return buildAuthResponse(token, user, resolveStoreName(user.getStoreId()));
    }

    private AuthResponse buildAuthResponse(String token, User user, String storeName) {
        AuthResponse response = new AuthResponse(
                token,
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getPhoneNumber(),
                user.getRole().name()
        );
        response.setTotpEnabled(Boolean.TRUE.equals(user.getTotpEnabled()));
        response.setStoreId(user.getStoreId());
        response.setStoreName(storeName);
        return response;
    }

    private Store findStoreForUser(User user) {
        if (user == null || user.getStoreId() == null || storeRepository == null) {
            return null;
        }
        return storeRepository.findById(user.getStoreId()).orElse(null);
    }

    private String resolveStoreName(Long storeId) {
        if (storeId == null || storeRepository == null) {
            return null;
        }
        return storeRepository.findById(storeId)
                .map(Store::getName)
                .orElse(null);
    }

    private boolean isStoreSuspended(User user) {
        return isStoreSuspended(user, findStoreForUser(user));
    }

    private boolean isStoreSuspended(User user, Store store) {
        if (user == null || user.getRole() == User.UserRole.SUPER_ADMIN || user.getStoreId() == null || storeRepository == null) {
            return false;
        }
        return store == null || !Boolean.TRUE.equals(store.getIsActive());
    }

    private Long resolveRegistrationStoreId(boolean firstUser) {
        if (firstUser) {
            return 1L;
        }
        Long contextStoreId = TenantContext.getStoreId();
        if (contextStoreId != null) {
            return contextStoreId;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal())) {
            return userRepository.findByUsername(authentication.getName())
                    .map(User::getStoreId)
                    .orElse(1L);
        }
        return 1L;
    }

    private ResponseCookie buildRefreshCookie(String value, long maxAgeSeconds) {
        return ResponseCookie.from(refreshCookieName, value)
                .httpOnly(true)
                .secure(refreshCookieSecure)
                .sameSite(refreshCookieSameSite)
                .path("/api/auth")
                .maxAge(maxAgeSeconds)
                .build();
    }

    private String extractRefreshCookie(HttpServletRequest request) {
        if (request == null || request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (refreshCookieName.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private boolean isMobileClient(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String platform = request.getHeader("X-Client-Platform");
        return platform != null && "mobile".equalsIgnoreCase(platform.trim());
    }

    private boolean matchesBootstrapSecret(String expected, String provided) {
        if (provided == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8));
    }

    public ResponseEntity<Void> logout(String authorization) {
        return logout(authorization, null, null);
    }

    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody(required = false) RefreshTokenRequest refreshBody,
            HttpServletRequest httpRequest) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new IllegalArgumentException("Authorization header must contain a bearer token");
        }
        String token = authorization.substring(7).trim();
        if (token.isEmpty()) {
            throw new IllegalArgumentException("Authorization header must contain a bearer token");
        }
        tokenRevocationService.revoke(token);
        if (customUserDetailsService != null) {
            try {
                customUserDetailsService.evictUser(jwtTokenProvider.extractUsername(token));
            } catch (Exception ignored) {
                // Best-effort cache eviction on logout
            }
        }

        if (refreshTokenService != null) {
            String rawRefresh = extractRefreshCookie(httpRequest);
            if ((rawRefresh == null || rawRefresh.isBlank()) && refreshBody != null) {
                rawRefresh = refreshBody.getRefreshToken();
            }
            refreshTokenService.revokeByRawToken(rawRefresh);
        }

        ResponseCookie cleared = buildRefreshCookie("", 0);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    private boolean isCurrentUserAdminOrManager() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.isAuthenticated()
                && authentication.getAuthorities().stream().anyMatch(authority ->
                        "ROLE_ADMIN".equals(authority.getAuthority()) || "ROLE_MANAGER".equals(authority.getAuthority()));
    }

    private User getAuthenticatedUserEntity() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String username = authentication.getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getPrincipal().equals("anonymousUser")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new MessageResponse("Not authenticated"));
        }

        User user = getAuthenticatedUserEntity();
        return ResponseEntity.ok(buildAuthResponse(null, user));
    }

    @PutMapping("/profile")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> updateProfile(@Valid @RequestBody com.sanitaryware.crm.dto.UpdateProfileRequest request) {
        User user = getAuthenticatedUserEntity();

        if (request.getFullName() != null) {
            String cleanName = request.getFullName().trim();
            if (cleanName.isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(new MessageResponse("Full name cannot be blank"));
            }
            user.setFullName(cleanName);
        }
        if (request.getPhoneNumber() != null) {
            String cleanPhone = request.getPhoneNumber().trim();
            if (!cleanPhone.isEmpty() && !cleanPhone.matches("^[0-9+() -]{7,15}$")) {
                return ResponseEntity.badRequest()
                        .body(new MessageResponse("Phone number must contain only valid digits and phone characters"));
            }
            user.setPhoneNumber(cleanPhone.isEmpty() ? null : cleanPhone);
        }
        if (request.getEmail() != null) {
            String cleanEmail = request.getEmail().trim().toLowerCase();
            if (cleanEmail.isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(new MessageResponse("Email cannot be blank"));
            }
            if (!cleanEmail.equalsIgnoreCase(user.getEmail()) && userRepository.existsByEmailIgnoreCase(cleanEmail)) {
                return ResponseEntity.badRequest()
                        .body(new MessageResponse("Email already in use by another account"));
            }
            user.setEmail(cleanEmail);
        }

        boolean passwordChanged = false;
        if (request.getNewPassword() != null && !request.getNewPassword().isEmpty()) {
            if (request.getCurrentPassword() == null || !passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
                return ResponseEntity.badRequest()
                        .body(new MessageResponse("Incorrect current password"));
            }
            user.setPassword(passwordEncoder.encode(request.getNewPassword()));
            passwordChanged = true;
        }

        User updatedUser = userRepository.save(user);
        if (passwordChanged && customUserDetailsService != null) {
            customUserDetailsService.evictUser(updatedUser.getUsername());
        }

        auditService.logEvent("UPDATE_PROFILE", "USER", updatedUser.getId(),
                "Updated profile for " + updatedUser.getUsername() + (passwordChanged ? " (password changed)" : ""));

        return ResponseEntity.ok(buildAuthResponse(null, updatedUser));
    }
}
