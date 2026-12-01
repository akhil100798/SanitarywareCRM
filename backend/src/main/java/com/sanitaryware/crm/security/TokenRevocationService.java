package com.sanitaryware.crm.security;

import io.jsonwebtoken.Claims;
import com.sanitaryware.crm.entity.RevokedToken;
import com.sanitaryware.crm.repository.RevokedTokenRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class TokenRevocationService {

    private final JwtTokenProvider jwtTokenProvider;
    private final RevokedTokenRepository revokedTokenRepository;

    public TokenRevocationService(JwtTokenProvider jwtTokenProvider, RevokedTokenRepository revokedTokenRepository) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.revokedTokenRepository = revokedTokenRepository;
    }

    @Transactional
    public void revoke(String token) {
        String normalizedToken = token == null ? "" : token.trim();
        if (normalizedToken.isEmpty()) {
            throw new IllegalArgumentException("Authorization header must contain a bearer token");
        }
        Claims claims = jwtTokenProvider.extractClaim(normalizedToken, claimSet -> claimSet);
        LocalDateTime expiresAt = LocalDateTime.ofInstant(
                claims.getExpiration().toInstant(), ZoneOffset.UTC);
        if (expiresAt.isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            revokedTokenRepository.save(new RevokedToken(tokenFingerprint(normalizedToken), expiresAt));
        }
    }

    @Transactional(readOnly = true)
    public boolean isRevoked(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        return revokedTokenRepository.existsByTokenFingerprintAndExpiresAtAfter(
                tokenFingerprint(token.trim()), LocalDateTime.now(ZoneOffset.UTC));
    }

    @Scheduled(fixedDelayString = "${security.token-revocation.cleanup-interval-ms:3600000}")
    @Transactional
    public void purgeExpiredTokens() {
        revokedTokenRepository.deleteByExpiresAtBefore(LocalDateTime.now(ZoneOffset.UTC));
    }

    private String tokenFingerprint(String token) {
        String normalizedToken = token == null ? "" : token.trim();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(normalizedToken.getBytes(StandardCharsets.UTF_8));
            StringBuilder fingerprint = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                fingerprint.append(String.format("%02x", value));
            }
            return fingerprint.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
