package com.jewelry.backend.service;

import com.jewelry.backend.dto.CreateRazorpayOrderRequest;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** When online payment may be offered; nothing here touches the gateway. */
class PaymentServiceTest {

    private static PaymentService service(String keyId, String secret, boolean allowTestMode) {
        PaymentService service = new PaymentService();
        ReflectionTestUtils.setField(service, "razorpayKeyId", keyId);
        ReflectionTestUtils.setField(service, "razorpayKeySecret", secret);
        ReflectionTestUtils.setField(service, "allowTestMode", allowTestMode);
        return service;
    }

    @Test
    void missingKeysMeanNoOnlinePayment() {
        assertThat(service("", "", false).onlinePaymentsAvailable()).isFalse();
        assertThat(service(null, null, true).onlinePaymentsAvailable()).isFalse();
        assertThat(service("rzp_live_dummy", " ", false).onlinePaymentsAvailable()).isFalse();
    }

    @Test
    void liveKeysAreAcceptedAndTestKeysOnlyWhenAllowed() {
        assertThat(service("rzp_live_dummy", "dummy", false).onlinePaymentsAvailable()).isTrue();
        assertThat(service("rzp_test_dummy", "dummy", false).onlinePaymentsAvailable()).isFalse();
        assertThat(service("rzp_test_dummy", "dummy", true).onlinePaymentsAvailable()).isTrue();
    }

    /** A test card used to give a validly signed payment, and so a "paid" order for nothing. */
    @Test
    void noGatewayOrderIsCreatedWithATestKey() {
        PaymentService service = service("rzp_test_dummy", "dummy", false);
        assertThatThrownBy(() -> service.createRazorpayOrder(new CreateRazorpayOrderRequest()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not available yet");
    }
}
