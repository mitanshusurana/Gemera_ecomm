package com.jewelry.backend.controller;

import com.jewelry.backend.dto.AuthResponse;
import com.jewelry.backend.dto.LoginRequest;
import com.jewelry.backend.dto.RegisterRequest;
import com.jewelry.backend.dto.RefreshTokenRequest;
import com.jewelry.backend.security.AccessService;
import com.jewelry.backend.security.StaffPermissions;
import com.jewelry.backend.service.AuthService;
import org.springframework.security.access.prepost.PreAuthorize;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.scheduling.annotation.Scheduled;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Auth management APIs")
public class AuthController {

    @Autowired
    AuthService authService;

    @Autowired
    AccessService access;

    private final ConcurrentHashMap<String, AtomicInteger> loginAttempts = new ConcurrentHashMap<>();

    @Scheduled(fixedRate = 60000)
    public void resetLoginAttempts() {
        loginAttempts.clear();
    }

    @PostMapping("/register")
    @Operation(summary = "Register new user")
    @ApiResponse(responseCode = "201", description = "User registered successfully")
    public ResponseEntity<AuthResponse> register(@RequestBody RegisterRequest request) {
        return ResponseEntity.status(201).body(authService.register(request));
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate user")
    @ApiResponse(responseCode = "200", description = "Login successful")
    public ResponseEntity<?> login(@RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        // Keyed by client and account: behind the proxy getRemoteAddr() is
        // Caddy's address, which put every shopper in one shared bucket.
        String email = request.getEmail() == null ? "" : request.getEmail().trim().toLowerCase(java.util.Locale.ROOT);
        String key = com.jewelry.backend.util.ClientIp.of(httpRequest) + "|" + email;
        AtomicInteger attempts = loginAttempts.computeIfAbsent(key, k -> new AtomicInteger(0));

        if (attempts.incrementAndGet() > 5) {
            return ResponseEntity.status(429).body(Map.of("message", "Too many login attempts. Please try again later."));
        }
        
        AuthResponse response = authService.login(request);
        attempts.set(0); // reset on success
        return ResponseEntity.ok(response);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Refresh JWT token")
    public ResponseEntity<AuthResponse> refresh(@RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refreshToken(request.getRefreshToken()));
    }

    /**
     * Role and permission keys of the signed-in user. The admin SPA fetches
     * this after login to decide which routes and buttons to show; the API
     * still enforces every key server-side.
     */
    @GetMapping("/me/permissions")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Role and permission keys of the current user")
    public ResponseEntity<Map<String, Object>> myPermissions() {
        String role = access.currentRole();
        return ResponseEntity.ok(Map.of(
                "role", role == null ? StaffPermissions.ROLE_USER : role,
                "staff", access.isStaff(),
                "permissions", new java.util.ArrayList<>(access.currentPermissions())
        ));
    }

    @PostMapping("/logout")
    @Operation(summary = "Logout user")
    public ResponseEntity<Map<String, String>> logout(
            @RequestBody(required = false) RefreshTokenRequest request, java.security.Principal principal) {
        // The access token simply expires; the refresh token is what keeps a
        // session alive, so it is revoked here. Either the token in the body
        // or the signed-in user's token is enough.
        authService.logout(request == null ? null : request.getRefreshToken(),
                principal == null ? null : principal.getName());
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Request password reset email")
    public ResponseEntity<Map<String, String>> forgotPassword(@RequestBody Map<String, String> request) {
        authService.forgotPassword(request.get("email"));
        return ResponseEntity.ok(Map.of("message", "If an account exists, a reset email has been sent."));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Reset password with token")
    public ResponseEntity<Map<String, String>> resetPassword(@RequestBody Map<String, String> request) {
        authService.resetPassword(request.get("token"), request.get("newPassword"));
        return ResponseEntity.ok(Map.of("message", "Password reset successfully."));
    }
}
