package com.sanitaryware.crm.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Fail-fast startup validator for required production secrets and storage settings.
 */
@Slf4j
@Component
@Profile("prod")
public class ProductionEnvStartupRunner implements ApplicationRunner {

    @Value("${jwt.secret:}")
    private String jwtSecret;

    @Value("${app.cors.allowed-origin-patterns:}")
    private String corsAllowedOriginPatterns;

    @Value("${app.bootstrap.secret:}")
    private String bootstrapSecret;

    @Value("${app.storage.provider:local}")
    private String storageProvider;

    @Value("${app.storage.r2.endpoint:}")
    private String r2Endpoint;

    @Value("${app.storage.r2.access-key-id:}")
    private String r2AccessKeyId;

    @Value("${app.storage.r2.secret-access-key:}")
    private String r2SecretAccessKey;

    @Value("${app.storage.r2.bucket-name:}")
    private String r2BucketName;

    @Override
    public void run(ApplicationArguments args) {
        validateRequiredProdEnvironment(
                jwtSecret,
                corsAllowedOriginPatterns,
                bootstrapSecret,
                storageProvider,
                r2Endpoint,
                r2AccessKeyId,
                r2SecretAccessKey,
                r2BucketName
        );
        log.info("Production startup environment verification passed.");
    }

    public static void validateRequiredProdEnvironment(
            String jwtSecret,
            String corsAllowedOriginPatterns,
            String bootstrapSecret,
            String storageProvider,
            String r2Endpoint,
            String r2AccessKeyId,
            String r2SecretAccessKey,
            String r2BucketName
    ) {
        ProductionConfigurationValidator.validateJwtSecret(jwtSecret);
        ProductionConfigurationValidator.validateCorsOrigins(corsAllowedOriginPatterns);
        if (bootstrapSecret == null || bootstrapSecret.trim().isEmpty()) {
            throw new IllegalStateException("Production APP_BOOTSTRAP_SECRET must be configured and non-empty.");
        }
        String normalizedSecret = bootstrapSecret.trim().toLowerCase();
        if (normalizedSecret.contains("replace_with")
                || normalizedSecret.contains("changeme")
                || normalizedSecret.contains("change-me")) {
            throw new IllegalStateException("Production APP_BOOTSTRAP_SECRET cannot use a placeholder value.");
        }

        boolean r2Enabled = "r2".equalsIgnoreCase(storageProvider == null ? "" : storageProvider.trim())
                || (r2BucketName != null && !r2BucketName.trim().isEmpty());
        if (r2Enabled) {
            if (isBlank(r2Endpoint) || isBlank(r2AccessKeyId) || isBlank(r2SecretAccessKey) || isBlank(r2BucketName)) {
                throw new IllegalStateException(
                        "Cloudflare R2 storage requires R2_ENDPOINT, R2_ACCESS_KEY_ID, R2_SECRET_ACCESS_KEY, and R2_BUCKET_NAME.");
            }
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
