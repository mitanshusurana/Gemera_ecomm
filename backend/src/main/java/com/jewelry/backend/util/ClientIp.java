package com.jewelry.backend.util;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The address of the client that sent a request. In production Caddy is the
 * only way in and it appends the address it accepted the connection from to
 * X-Forwarded-For, so the rightmost entry is the one a client cannot forge.
 * The leftmost entry is whatever the client chose to send and must never be
 * used as a rate-limit key: rotating it would give an attacker a fresh bucket
 * on every request.
 */
public final class ClientIp {

    private ClientIp() {
    }

    public static String of(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] hops = forwarded.split(",");
            for (int i = hops.length - 1; i >= 0; i--) {
                String hop = hops[i].trim();
                if (!hop.isEmpty()) {
                    return hop;
                }
            }
        }
        return request.getRemoteAddr();
    }
}
