package com.jewelry.backend.service;

import com.jewelry.backend.entity.EmailSubscription;
import com.jewelry.backend.repository.EmailSubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Newsletter sign-up (public POST /email/subscribe) and the sender address. */
class EmailServiceTest {

    private EmailService service;
    private EmailSubscriptionRepository subscriptions;

    @BeforeEach
    void setUp() {
        subscriptions = mock(EmailSubscriptionRepository.class);
        when(subscriptions.findByEmail(anyString())).thenReturn(Optional.empty());
        service = new EmailService();
        ReflectionTestUtils.setField(service, "subscriptionRepository", subscriptions);
    }

    @Test
    void aMissingOrMalformedAddressIsRejected() {
        assertThatThrownBy(() -> service.subscribe(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.subscribe("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.subscribe("not-an-email")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.subscribe("a@b@c")).isInstanceOf(IllegalArgumentException.class);
        verify(subscriptions, never()).save(any());
    }

    @Test
    void theAddressIsStoredTrimmedAndLowerCased() {
        service.subscribe("  Asha.Verma@Example.COM ");
        ArgumentCaptor<EmailSubscription> saved = ArgumentCaptor.forClass(EmailSubscription.class);
        verify(subscriptions).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("asha.verma@example.com");
        assertThat(saved.getValue().isActive()).isTrue();
    }

    @Test
    void theSenderIsMailFromWhenSetAndTheSmtpLoginOtherwise() {
        ReflectionTestUtils.setField(service, "smtpUsername", "smtp-login@example.com");
        ReflectionTestUtils.setField(service, "configuredFrom", "");
        assertThat(service.fromAddress()).isEqualTo("smtp-login@example.com");
        ReflectionTestUtils.setField(service, "configuredFrom", "Caratloop <hello@example.com>");
        assertThat(service.fromAddress()).isEqualTo("Caratloop <hello@example.com>");
    }
}
