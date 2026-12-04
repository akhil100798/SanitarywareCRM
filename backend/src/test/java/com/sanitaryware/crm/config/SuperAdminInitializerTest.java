package com.sanitaryware.crm.config;

import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SuperAdminInitializerTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private SuperAdminInitializer initializer;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        initializer = new SuperAdminInitializer(userRepository, passwordEncoder);
        when(passwordEncoder.encode("SuperSecret!123")).thenReturn("$2a$10$encoded");
    }

    @Test
    void skipsInitializationWhenEnvCredentialsMissing() {
        ReflectionTestUtils.setField(initializer, "superAdminUsername", "");
        ReflectionTestUtils.setField(initializer, "superAdminPassword", "");

        initializer.run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
    }

    @Test
    void skipsInitializationWhenSuperAdminAlreadyExists() {
        ReflectionTestUtils.setField(initializer, "superAdminUsername", "platformadmin");
        ReflectionTestUtils.setField(initializer, "superAdminPassword", "SuperSecret!123");
        when(userRepository.countByRole(User.UserRole.SUPER_ADMIN)).thenReturn(1L);

        initializer.run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
    }

    @Test
    void createsSuperAdminWithNullStoreIdWhenAbsent() {
        ReflectionTestUtils.setField(initializer, "superAdminUsername", "platformadmin");
        ReflectionTestUtils.setField(initializer, "superAdminPassword", "SuperSecret!123");
        ReflectionTestUtils.setField(initializer, "superAdminEmail", "ops@platform.io");
        when(userRepository.countByRole(User.UserRole.SUPER_ADMIN)).thenReturn(0L);
        when(userRepository.existsByUsernameIgnoreCase("platformadmin")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("ops@platform.io")).thenReturn(false);

        initializer.run(new DefaultApplicationArguments());

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getUsername()).isEqualTo("platformadmin");
        assertThat(saved.getEmail()).isEqualTo("ops@platform.io");
        assertThat(saved.getPassword()).isEqualTo("$2a$10$encoded");
        assertThat(saved.getRole()).isEqualTo(User.UserRole.SUPER_ADMIN);
        assertThat(saved.getStoreId()).isNull();
        assertThat(saved.getIsActive()).isTrue();
    }
}
