package com.jewelry.backend.service;

import com.jewelry.backend.entity.RefreshToken;
import com.jewelry.backend.entity.User;
import com.jewelry.backend.repository.RefreshTokenRepository;
import com.jewelry.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class RefreshTokenService {

    @Value("${spring.security.jwt.refresh-expiration-ms:86400000}")
    private Long refreshTokenDurationMs;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private UserRepository userRepository;

    public Optional<RefreshToken> findByToken(String token) {
        return refreshTokenRepository.findByToken(token);
    }

    /**
     * Issues a fresh refresh token for the user. The entity maps the user
     * one-to-one, so Hibernate creates refresh_tokens.user_id as unique: the
     * user's existing row is rotated instead of inserting a second row, which
     * fails with a duplicate key. The newest sign-in's token is the valid one.
     */
    public RefreshToken createRefreshToken(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("User not found"));
        RefreshToken refreshToken = refreshTokenRepository.findFirstByUser(user).orElseGet(RefreshToken::new);

        refreshToken.setUser(user);
        refreshToken.setExpiryDate(Instant.now().plusMillis(refreshTokenDurationMs));
        refreshToken.setToken(UUID.randomUUID().toString());

        refreshToken = refreshTokenRepository.save(refreshToken);
        return refreshToken;
    }

    /** Deletes the refresh token with this value, if there is one. */
    public void revoke(String token) {
        refreshTokenRepository.findByToken(token).ifPresent(refreshTokenRepository::delete);
    }

    /** Deletes the user's refresh token, ending every session that relies on it. */
    public void revokeForUser(User user) {
        refreshTokenRepository.findFirstByUser(user).ifPresent(refreshTokenRepository::delete);
    }

    /**
     * Rejects an expired token. It is not deleted here: the caller runs in a
     * read-only transaction that rolls back on the exception, so a delete
     * never took effect. The row is rotated by the user's next sign-in.
     */
    public RefreshToken verifyExpiration(RefreshToken token) {
        if (token.getExpiryDate().compareTo(Instant.now()) < 0) {
            throw new RuntimeException("Refresh token was expired. Please make a new signin request");
        }
        return token;
    }
}
