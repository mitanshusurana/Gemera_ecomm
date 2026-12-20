package com.jewelry.backend.service;

import com.jewelry.backend.dto.AuthResponse;
import com.jewelry.backend.dto.LoginRequest;
import com.jewelry.backend.dto.RegisterRequest;
import com.jewelry.backend.repository.RefreshTokenRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The refresh token handed out at login must be one that POST /auth/refresh
 * accepts afterwards. Runs against the H2 context of profile "test".
 */
@SpringBootTest
@ActiveProfiles("test")
class AuthRefreshTokenIntegrationTest {

    @Autowired
    AuthService authService;

    @Autowired
    RefreshTokenRepository refreshTokens;

    @Test
    void theRefreshTokenFromEachLoginCanBeExchangedForANewAccessToken() {
        String email = "refresh-" + UUID.randomUUID() + "@example.com";
        RegisterRequest register = new RegisterRequest();
        register.setEmail(email);
        register.setPassword("Secret-pass-123");
        register.setFirstName("Asha");
        register.setLastName("Verma");
        AuthResponse registered = authService.register(register);
        assertThat(authService.refreshToken(registered.getRefreshToken()).getToken()).isNotBlank();

        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword("Secret-pass-123");
        AuthResponse first = authService.login(login);
        assertThat(refreshTokens.findByToken(first.getRefreshToken())).isPresent();
        assertThat(authService.refreshToken(first.getRefreshToken()).getToken()).isNotBlank();

        // A second sign-in (another device, or after a logout) works too.
        AuthResponse second = authService.login(login);
        assertThat(authService.refreshToken(second.getRefreshToken()).getToken()).isNotBlank();
    }
}
