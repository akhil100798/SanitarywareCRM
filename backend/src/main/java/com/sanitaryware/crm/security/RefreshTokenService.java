package com.sanitaryware.crm.security;

import com.sanitaryware.crm.entity.RefreshToken;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Persists, rotates, revokes, and detects reuse of HttpOnly refresh tokens.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${jwt.refresh-expiration:604800000}")
    private long refreshExpirationMs = 604800000L;

    public record RotationResult(User user, String rawToken, long ttlSeconds) {}

    @Transactional
    public RotationResult issueInitialToken(User user) {
        String familyId = UUID.randomUUID().toString();
        return persistToken(user, familyId);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public RotationResult rotate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token is required");
        }
        String tokenHash = TokenHashUtil.sha256Hex(rawToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token"));

        if (Boolean.TRUE.equals(existing.getRevoked())) {
            refreshTokenRepository.revokeAllByFamilyId(existing.getFamilyId());
            log.warn("Refresh token reuse detected for userId={} familyId={}; entire family revoked",
                    existing.getUser().getId(), existing.getFamilyId());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token reuse detected. Please sign in again.");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (existing.getExpiresAt().isBefore(now)) {
            existing.setRevoked(true);
            refreshTokenRepository.save(existing);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token expired");
        }

        User user = existing.getUser();
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            refreshTokenRepository.revokeAllByFamilyId(existing.getFamilyId());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account is deactivated");
        }

        RotationResult next = persistToken(user, existing.getFamilyId());
        existing.setRevoked(true);
        existing.setReplacedByHash(TokenHashUtil.sha256Hex(next.rawToken()));
        refreshTokenRepository.save(existing);
        return next;
    }

    @Transactional
    public void revokeByRawToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHash(TokenHashUtil.sha256Hex(rawToken))
                .ifPresent(token -> refreshTokenRepository.revokeAllByFamilyId(token.getFamilyId()));
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        if (userId != null) {
            refreshTokenRepository.revokeAllByUserId(userId);
        }
    }

    @Scheduled(fixedDelayString = "${security.token-revocation.cleanup-interval-ms:3600000}")
    @Transactional
    public void purgeExpiredTokens() {
        refreshTokenRepository.deleteByExpiresAtBefore(LocalDateTime.now(ZoneOffset.UTC));
    }

    private RotationResult persistToken(User user, String familyId) {
        String rawToken = TokenHashUtil.generateOpaqueToken(32);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setTokenHash(TokenHashUtil.sha256Hex(rawToken));
        entity.setFamilyId(familyId);
        entity.setCreatedAt(now);
        entity.setExpiresAt(now.plus(refreshExpirationMs, ChronoUnit.MILLIS));
        entity.setRevoked(false);
        refreshTokenRepository.save(entity);
        return new RotationResult(user, rawToken, Math.max(1L, refreshExpirationMs / 1000L));
    }
}
