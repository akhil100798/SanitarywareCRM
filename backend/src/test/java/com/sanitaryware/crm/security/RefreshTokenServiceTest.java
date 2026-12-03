package com.sanitaryware.crm.security;

import com.sanitaryware.crm.entity.RefreshToken;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.RefreshTokenRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @InjectMocks
    private RefreshTokenService refreshTokenService;

    @Test
    void rotate_ValidToken_RevokesOldAndIssuesNewInSameFamily() {
        User user = new User();
        user.setId(1L);
        user.setUsername("qaadmin");
        user.setIsActive(true);

        RefreshToken stored = new RefreshToken();
        stored.setId(10L);
        stored.setUser(user);
        stored.setFamilyId("fam-1");
        stored.setTokenHash(TokenHashUtil.sha256Hex("raw-old"));
        stored.setRevoked(false);
        stored.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(5));
        stored.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(7));

        when(refreshTokenRepository.findByTokenHash(stored.getTokenHash())).thenReturn(Optional.of(stored));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(i -> i.getArgument(0));

        RefreshTokenService.RotationResult result = refreshTokenService.rotate("raw-old");

        assertNotNull(result.rawToken());
        assertNotEquals("raw-old", result.rawToken());
        assertTrue(stored.getRevoked());
        assertEquals(TokenHashUtil.sha256Hex(result.rawToken()), stored.getReplacedByHash());
        verify(refreshTokenRepository, never()).revokeAllByFamilyId(any());
    }

    @Test
    void rotate_ReusedRevokedToken_RevokesEntireFamilyAndThrowsUnauthorized() {
        User user = new User();
        user.setId(2L);
        user.setIsActive(true);

        RefreshToken revoked = new RefreshToken();
        revoked.setUser(user);
        revoked.setFamilyId("fam-compromised");
        revoked.setTokenHash(TokenHashUtil.sha256Hex("stolen-raw"));
        revoked.setRevoked(true);
        revoked.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(1));

        when(refreshTokenRepository.findByTokenHash(revoked.getTokenHash())).thenReturn(Optional.of(revoked));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> refreshTokenService.rotate("stolen-raw"));

        assertEquals(401, ex.getStatusCode().value());
        verify(refreshTokenRepository).revokeAllByFamilyId("fam-compromised");
    }

    @Test
    void rotate_ExpiredToken_MarksRevokedAndThrowsUnauthorized() {
        User user = new User();
        user.setId(3L);
        user.setIsActive(true);

        RefreshToken expired = new RefreshToken();
        expired.setUser(user);
        expired.setFamilyId("fam-exp");
        expired.setTokenHash(TokenHashUtil.sha256Hex("exp-raw"));
        expired.setRevoked(false);
        expired.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(10));

        when(refreshTokenRepository.findByTokenHash(expired.getTokenHash())).thenReturn(Optional.of(expired));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> refreshTokenService.rotate("exp-raw"));

        assertEquals(401, ex.getStatusCode().value());
        assertTrue(expired.getRevoked());
        verify(refreshTokenRepository).save(expired);
    }
}
