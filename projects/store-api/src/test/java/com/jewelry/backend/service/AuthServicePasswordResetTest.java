package com.jewelry.backend.service;

import com.jewelry.backend.entity.User;
import com.jewelry.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * POST /auth/forgot-password answers "If an account exists, a reset email has
 * been sent" whatever the address; the service must not give the game away by
 * failing for unknown addresses.
 */
class AuthServicePasswordResetTest {

    private AuthService service;
    private UserRepository users;
    private JavaMailSender mail;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        mail = mock(JavaMailSender.class);
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());
        service = new AuthService();
        service.userRepository = users;
        service.mailSender = mail;
        service.frontendUrl = "https://shop.example";
    }

    @Test
    void anUnknownAddressIsNotAnError() {
        assertThatCode(() -> service.forgotPassword("nobody@example.com")).doesNotThrowAnyException();
        assertThatCode(() -> service.forgotPassword(null)).doesNotThrowAnyException();
        verify(mail, never()).send(any(SimpleMailMessage.class));
        verify(users, never()).save(any());
    }

    @Test
    void aKnownAddressGetsATokenEvenWhenTheMailServerFails() {
        User user = new User();
        user.setEmail("asha@example.com");
        when(users.findByEmail("asha@example.com")).thenReturn(Optional.of(user));
        doThrow(new MailSendException("smtp down")).when(mail).send(any(SimpleMailMessage.class));

        assertThatCode(() -> service.forgotPassword(" asha@example.com ")).doesNotThrowAnyException();
        assertThat(user.getResetToken()).isNotBlank();
        assertThat(user.getResetTokenExpiry()).isNotNull();
        verify(users).save(user);
    }
}
