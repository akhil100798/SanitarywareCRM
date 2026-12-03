package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.PasswordResetToken;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.PasswordResetTokenRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.LoginRateLimiter;
import com.sanitaryware.crm.security.RefreshTokenService;
import com.sanitaryware.crm.security.TokenHashUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordResetTokenRepository resetTokenRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private LoginRateLimiter loginRateLimiter;
    @Mock private AuditService auditService;
    @Mock private NotificationService notificationService;

    @InjectMocks
    private PasswordResetService passwordResetService;

    @Test
    void requestPasswordReset_UnknownEmail_DoesNotPersistOrEmail() {
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        passwordResetService.requestPasswordReset("missing@example.com", "127.0.0.1");

        verify(resetTokenRepository, never()).save(any());
        verify(notificationService, never()).sendEmail(any(), any(), any());
    }

    @Test
    void requestPasswordReset_ActiveUser_StoresHashedTokenAndEmailsLink() {
        ReflectionTestUtils.setField(passwordResetService, "notificationService", notificationService);
        ReflectionTestUtils.setField(passwordResetService, "frontendBaseUrl", "https://crm.example.com");

        User user = new User();
        user.setId(5L);
        user.setEmail("owner@example.com");
        user.setFullName("Owner");
        user.setIsActive(true);

        when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(user));
        when(resetTokenRepository.save(any(PasswordResetToken.class))).thenAnswer(i -> i.getArgument(0));

        passwordResetService.requestPasswordReset("Owner@Example.com ", "127.0.0.1");

        verify(resetTokenRepository).invalidateActiveTokensForUser(5L);
        ArgumentCaptor<PasswordResetToken> tokenCaptor = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(resetTokenRepository).save(tokenCaptor.capture());

        PasswordResetToken saved = tokenCaptor.getValue();
        assertEquals(64, saved.getToken().length());
        assertFalse(saved.getIsUsed());
        assertTrue(saved.getExpiryDate().isAfter(saved.getCreatedAt().plusMinutes(29)));
        verify(notificationService).sendEmail(eq("owner@example.com"), contains("Password Reset"), contains("https://crm.example.com/reset-password?token="));
    }

    @Test
    void resetPassword_ValidToken_UpdatesHashMarksUsedAndRevokesRefreshTokens() {
        User user = new User();
        user.setId(9L);
        user.setUsername("owner");
        user.setIsActive(true);

        String rawToken = "valid-raw-token-value";
        PasswordResetToken stored = new PasswordResetToken();
        stored.setUser(user);
        stored.setToken(TokenHashUtil.sha256Hex(rawToken));
        stored.setIsUsed(false);
        stored.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(5));
        stored.setExpiryDate(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(25));

        when(resetTokenRepository.findByToken(stored.getToken())).thenReturn(Optional.of(stored));
        when(passwordEncoder.encode("NewStrong@123")).thenReturn("bcrypt-hash");

        passwordResetService.resetPassword(rawToken, "NewStrong@123", "127.0.0.1");

        assertTrue(stored.getIsUsed());
        assertEquals("bcrypt-hash", user.getPassword());
        verify(userRepository).save(user);
        verify(refreshTokenService).revokeAllForUser(9L);
        verify(auditService).logEvent(eq("PASSWORD_RESET"), eq("USER"), eq(9L), any());
    }

    @Test
    void resetPassword_ExpiredToken_ThrowsIllegalArgumentException() {
        String rawToken = "expired-raw";
        PasswordResetToken stored = new PasswordResetToken();
        stored.setUser(new User());
        stored.setToken(TokenHashUtil.sha256Hex(rawToken));
        stored.setIsUsed(false);
        stored.setExpiryDate(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1));

        when(resetTokenRepository.findByToken(stored.getToken())).thenReturn(Optional.of(stored));

        assertThrows(IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(rawToken, "NewStrong@123", "127.0.0.1"));
        verify(userRepository, never()).save(any());
    }
}
