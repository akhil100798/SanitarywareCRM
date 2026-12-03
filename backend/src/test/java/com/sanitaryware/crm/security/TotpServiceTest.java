package com.sanitaryware.crm.security;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class TotpServiceTest {

    private final TotpService totpService = new TotpService();

    @Test
    void verifyCode_ValidWithinWindowAndRejectsWrongOrExpiredOffset() {
        String secret = totpService.generateSecret();
        assertEquals(32, secret.length());

        String uri = totpService.buildOtpAuthUri("qaadmin", secret);
        assertTrue(uri.startsWith("otpauth://totp/SanitarywareCRM"));
        assertTrue(uri.contains("secret=" + secret));

        Instant now = Instant.ofEpochSecond(1_700_000_010L);
        byte[] decoded = decodeTestBase32(secret);
        long counter = now.getEpochSecond() / 30L;
        String validCode = totpService.generateCodeForCounter(decoded, counter);
        String prevStepCode = totpService.generateCodeForCounter(decoded, counter - 1);
        String oldCode = totpService.generateCodeForCounter(decoded, counter - 3);

        assertTrue(totpService.verifyCodeAt(secret, validCode, now));
        assertTrue(totpService.verifyCodeAt(secret, prevStepCode, now));
        assertFalse(totpService.verifyCodeAt(secret, oldCode, now));
        assertFalse(totpService.verifyCodeAt(secret, "abcdef", now));
    }

    private byte[] decodeTestBase32(String base32) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        byte[] out = new byte[(base32.length() * 5) / 8];
        int buffer = 0, bits = 0, idx = 0;
        for (char c : base32.toCharArray()) {
            buffer = (buffer << 5) | alphabet.indexOf(c);
            bits += 5;
            if (bits >= 8) {
                out[idx++] = (byte) ((buffer >> (bits - 8)) & 0xFF);
                bits -= 8;
            }
        }
        return out;
    }
}
