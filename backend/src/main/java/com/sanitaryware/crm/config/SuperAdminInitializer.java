package com.sanitaryware.crm.config;

import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Env-gated production bootstrapper that creates the initial platform SUPER_ADMIN
 * user (with {@code store_id = NULL}) when no SUPER_ADMIN account exists yet.
 */
@Component
@Profile("prod")
@RequiredArgsConstructor
@Slf4j
public class SuperAdminInitializer implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.super-admin.username:}")
    private String superAdminUsername;

    @Value("${app.super-admin.password:}")
    private String superAdminPassword;

    @Value("${app.super-admin.email:}")
    private String superAdminEmail;

    @Override
    public void run(ApplicationArguments args) {
        if (superAdminUsername == null || superAdminUsername.isBlank()
                || superAdminPassword == null || superAdminPassword.isBlank()) {
            log.debug("Skipping SUPER_ADMIN initialization: APP_SUPER_ADMIN_USERNAME / APP_SUPER_ADMIN_PASSWORD not set");
            return;
        }

        if (userRepository.countByRole(User.UserRole.SUPER_ADMIN) > 0) {
            log.debug("Skipping SUPER_ADMIN initialization: an existing SUPER_ADMIN account is already present");
            return;
        }

        String cleanUsername = superAdminUsername.trim();
        if (userRepository.existsByUsernameIgnoreCase(cleanUsername)) {
            log.warn("Cannot bootstrap SUPER_ADMIN '{}': username already belongs to an existing user", cleanUsername);
            return;
        }

        String resolvedEmail = resolveEmail(cleanUsername);
        if (userRepository.existsByEmailIgnoreCase(resolvedEmail)) {
            log.warn("Cannot bootstrap SUPER_ADMIN '{}': email '{}' already belongs to an existing user",
                    cleanUsername, resolvedEmail);
            return;
        }

        User superAdmin = new User();
        superAdmin.setUsername(cleanUsername);
        superAdmin.setPassword(passwordEncoder.encode(superAdminPassword));
        superAdmin.setEmail(resolvedEmail);
        superAdmin.setFullName("Platform Super Admin");
        superAdmin.setRole(User.UserRole.SUPER_ADMIN);
        superAdmin.setStoreId(null);
        superAdmin.setIsActive(true);
        superAdmin.setTotpEnabled(false);

        userRepository.save(superAdmin);
        log.info("Provisioned initial SUPER_ADMIN account '{}'", cleanUsername);
    }

    private String resolveEmail(String cleanUsername) {
        if (superAdminEmail != null && !superAdminEmail.isBlank()) {
            return superAdminEmail.trim();
        }
        return cleanUsername.contains("@") ? cleanUsername : cleanUsername + "@platform.local";
    }
}
