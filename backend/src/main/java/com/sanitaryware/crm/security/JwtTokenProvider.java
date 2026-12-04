package com.sanitaryware.crm.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Component
public class JwtTokenProvider {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration}")
    private Long expiration;

    @PostConstruct
    void validateConfiguration() {
        if (secret == null || secret.trim().length() < 32) {
            throw new IllegalStateException("JWT_SECRET must be set to at least 32 characters");
        }
        if (expiration == null || expiration <= 0) {
            throw new IllegalStateException("JWT_EXPIRATION_MS must be greater than zero");
        }
    }

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    private static final long TWO_FACTOR_CHALLENGE_EXPIRATION_MS = 5 * 60 * 1000L;

    public String generateToken(String username, String role) {
        return generateToken(username, role, null);
    }

    public String generateToken(String username, String role, Long storeId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", role);
        if (storeId != null) {
            claims.put("storeId", storeId);
        }
        return createToken(claims, username, expiration);
    }

    public Long extractStoreId(String token) {
        Object rawStoreId = extractClaim(token, claims -> claims.get("storeId"));
        if (rawStoreId == null) {
            return null;
        }
        if (rawStoreId instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(rawStoreId.toString());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid storeId claim in JWT", ex);
        }
    }

    public String generateTwoFactorChallengeToken(String username) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("scope", "2FA_PENDING");
        return createToken(claims, username, TWO_FACTOR_CHALLENGE_EXPIRATION_MS);
    }

    public String extractTwoFactorUsername(String token) {
        Claims claims = extractAllClaims(token);
        String scope = claims.get("scope", String.class);
        if (!"2FA_PENDING".equals(scope)) {
            throw new IllegalArgumentException("Invalid two-factor challenge token");
        }
        Date exp = claims.getExpiration();
        if (exp == null || !exp.after(new Date())) {
            throw new IllegalArgumentException("Two-factor challenge token expired");
        }
        String subject = claims.getSubject();
        if (subject == null || subject.trim().isEmpty()) {
            throw new IllegalArgumentException("Two-factor challenge subject missing");
        }
        return subject.trim();
    }

    private String createToken(Map<String, Object> claims, String subject, long ttlMillis) {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + ttlMillis);

        return Jwts.builder()
                .claims(claims)
                .id(java.util.UUID.randomUUID().toString())
                .subject(subject)
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(getSigningKey(), Jwts.SIG.HS256)
                .compact();
    }

    public String extractUsername(String token) {
        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException("JWT token cannot be null or empty");
        }
        String username = extractClaim(token, Claims::getSubject);
        if (username == null || username.trim().isEmpty()) {
            throw new IllegalArgumentException("JWT subject cannot be null or empty");
        }
        return username.trim();
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    private Claims extractAllClaims(String token) {
        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException("JWT token cannot be null or empty");
        }
        String trimmed = token.trim();
        assertCanonicalBase64UrlSegments(trimmed);
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(trimmed)
                .getPayload();
    }

    private void assertCanonicalBase64UrlSegments(String jwt) {
        String[] parts = jwt.split("\\.", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException("Malformed JWT structure");
        }
        Base64.Decoder decoder = Base64.getUrlDecoder();
        Base64.Encoder canonicalEncoder = Base64.getUrlEncoder().withoutPadding();
        for (String part : parts) {
            if (part.isEmpty()) {
                throw new IllegalArgumentException("Malformed JWT segment");
            }
            byte[] decoded = decoder.decode(part);
            if (!canonicalEncoder.encodeToString(decoded).equals(part)) {
                throw new IllegalArgumentException("Non-canonical JWT Base64URL encoding");
            }
        }
    }

    public Boolean validateToken(String token, UserDetails userDetails) {
        if (token == null || token.trim().isEmpty() || userDetails == null) {
            return false;
        }
        try {
            Claims claims = extractAllClaims(token);
            if ("2FA_PENDING".equals(claims.get("scope", String.class))) {
                return false;
            }
            String subject = claims.getSubject();
            if (subject == null || subject.trim().isEmpty()) {
                return false;
            }
            return userDetails.getUsername().equals(subject.trim())
                    && claims.getExpiration() != null && claims.getExpiration().after(new Date());
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
}
