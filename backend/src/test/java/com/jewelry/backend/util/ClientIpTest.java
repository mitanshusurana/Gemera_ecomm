package com.jewelry.backend.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpTest {

    @Test
    void usesTheAddressTheProxyAppended() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.18.0.5");
        // The first entry is whatever the client sent; Caddy appends the real one.
        request.addHeader("X-Forwarded-For", "1.2.3.4, 203.0.113.9");
        assertEquals("203.0.113.9", ClientIp.of(request));
    }

    @Test
    void fallsBackToTheSocketAddress() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.7");
        assertEquals("198.51.100.7", ClientIp.of(request));
        request.addHeader("X-Forwarded-For", " , ");
        assertEquals("198.51.100.7", ClientIp.of(request));
    }
}
