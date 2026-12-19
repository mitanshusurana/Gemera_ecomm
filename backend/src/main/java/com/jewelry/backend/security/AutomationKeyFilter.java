package com.jewelry.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Authenticates the scheduled cloud teams (docs/AUTOMATION.md).
 *
 * A request whose {@code X-Automation-Key} header equals {@code automation.api-key}
 * (env {@code AUTOMATION_API_KEY}) is signed in as {@value #PRINCIPAL} with the
 * {@code AUTOMATION} role, whose permissions are fixed in {@link StaffPermissions}.
 * A blank key disables the filter; a wrong key is ignored (the request continues
 * unauthenticated and is refused by the URL rules). The comparison is constant-time
 * and the key is never logged. Keys shorter than 32 characters are refused at start-up
 * so a guessable key cannot be configured by mistake.
 */
@Component
public class AutomationKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Automation-Key";
    public static final String PRINCIPAL = "automation@caratloop.system";
    static final int MIN_KEY_LENGTH = 32;

    private final byte[] key;

    public AutomationKeyFilter(@Value("${automation.api-key:}") String configuredKey) {
        String k = configuredKey == null ? "" : configuredKey.trim();
        if (!k.isEmpty() && k.length() < MIN_KEY_LENGTH) {
            throw new IllegalStateException("AUTOMATION_API_KEY must be at least " + MIN_KEY_LENGTH
                    + " characters (or empty to disable automation access).");
        }
        this.key = k.isEmpty() ? null : k.getBytes(StandardCharsets.UTF_8);
    }

    public boolean isEnabled() {
        return key != null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (key != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            String presented = request.getHeader(HEADER);
            if (presented != null && MessageDigest.isEqual(key, presented.trim().getBytes(StandardCharsets.UTF_8))) {
                UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                        PRINCIPAL, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + StaffPermissions.ROLE_AUTOMATION)));
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }
        chain.doFilter(request, response);
    }
}
