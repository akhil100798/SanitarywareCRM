package com.sanitaryware.crm.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProductionEnvStartupRunnerTest {

    private static final String VALID_JWT = "very-strong-production-jwt-secret-key-at-least-32-chars!";
    private static final String VALID_CORS = "https://sanitaryware-crm.vercel.app";

    @Test
    void validProdEnvironment_PassesWithLocalOrCompleteR2() {
        assertDoesNotThrow(() -> ProductionEnvStartupRunner.validateRequiredProdEnvironment(
                VALID_JWT, VALID_CORS, "prod-bootstrap-secret-2026", "local", "", "", "", ""));

        assertDoesNotThrow(() -> ProductionEnvStartupRunner.validateRequiredProdEnvironment(
                VALID_JWT, VALID_CORS, "prod-bootstrap-secret-2026", "r2",
                "https://acct.r2.cloudflarestorage.com", "key", "secret", "crm-bucket"));
    }

    @Test
    void missingBootstrapSecretOrIncompleteR2_FailsFast() {
        assertThrows(IllegalStateException.class, () ->
                ProductionEnvStartupRunner.validateRequiredProdEnvironment(
                        VALID_JWT, VALID_CORS, "", "local", "", "", "", ""));

        assertThrows(IllegalStateException.class, () ->
                ProductionEnvStartupRunner.validateRequiredProdEnvironment(
                        "short", VALID_CORS, "prod-bootstrap-secret-2026", "local", "", "", "", ""));

        assertThrows(IllegalStateException.class, () ->
                ProductionEnvStartupRunner.validateRequiredProdEnvironment(
                        VALID_JWT, VALID_CORS, "prod-bootstrap-secret-2026", "r2",
                        "https://acct.r2.cloudflarestorage.com", "", "secret", "crm-bucket"));
    }
}
