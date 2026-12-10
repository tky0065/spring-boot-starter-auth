package com.enokdev.spring_boot_starter_auth.services;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.entities.RefreshToken;
import com.enokdev.spring_boot_starter_auth.exeption.InvalidRefreshTokenException;
import com.enokdev.spring_boot_starter_auth.repositories.RefreshTokenRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Émission, rotation et révocation des refresh tokens (ADR-0001).
 * <p>
 * La valeur est opaque (32 octets aléatoires, base64url) ; seul son hash SHA-256 est stocké. Chaque usage
 * fait une rotation. La réutilisation d'un refresh token déjà utilisé révoque toute sa lignée. Les entrées
 * expirées d'une lignée sont supprimées à chaque rotation ; à la révocation, ses entrées utilisées ou expirées
 * sont supprimées et le dernier refresh token reste comme marqueur révoqué jusqu'à la purge par l'application hôte.
 * <p>
 * Les rejets ne défont pas la transaction : une révocation reste acquise même si l'appel se termine en 401.
 */
@Slf4j
@Transactional(noRollbackFor = InvalidRefreshTokenException.class)
public class RefreshTokenService {

    private static final int VALUE_BYTES = 32;

    private final RefreshTokenRepository repository;
    private final Duration refreshTokenTtl;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository repository, Duration refreshTokenTtl, Clock clock) {
        this.repository = repository;
        this.refreshTokenTtl = refreshTokenTtl;
        this.clock = clock;
    }

    /**
     * Ouvre une nouvelle lignée pour l'utilisateur (login) et renvoie son premier refresh token.
     */
    public IssuedRefreshToken open(AuthUser user) {
        return issue(user, UUID.randomUUID().toString(), clock.instant());
    }

    /**
     * Rotation : consomme le refresh token présenté et en émet un nouveau dans la même lignée.
     *
     * @throws InvalidRefreshTokenException si le refresh token est inconnu, révoqué, déjà utilisé
     *                                      (la lignée est alors révoquée) ou expiré
     */
    public IssuedRefreshToken rotate(String value) {
        return rotate(value, user -> true);
    }

    /**
     * Rotation réservée aux utilisateurs acceptés par {@code userMayRefresh} (contrôlé après le token et avant
     * la rotation). Un refus ne consomme ni ne révoque le refresh token.
     *
     * @throws InvalidRefreshTokenException comme {@link #rotate(String)}, ou si l'utilisateur est refusé
     */
    public IssuedRefreshToken rotate(String value, Predicate<AuthUser> userMayRefresh) {
        Instant now = clock.instant();
        RefreshToken current = find(value)
                .orElseThrow(() -> new InvalidRefreshTokenException("Unknown refresh token"));
        String lineageId = current.getLineageId();

        if (current.getRevokedAt() != null) {
            throw new InvalidRefreshTokenException("Refresh token revoked");
        }
        if (current.getUsedAt() != null) {
            reuseDetected(lineageId, now);
        }
        if (!current.getExpiresAt().isAfter(now)) {
            throw new InvalidRefreshTokenException("Refresh token expired");
        }
        if (!userMayRefresh.test(current.getUser())) {
            throw new InvalidRefreshTokenException("User may not refresh (disabled or locked)");
        }
        if (repository.markUsed(current.getId(), now) == 0) {
            // Un usage concurrent ou une révocation est passé avant nous.
            reuseDetected(lineageId, now);
        }

        repository.deleteExpiredInLineage(lineageId, now);
        return issue(current.getUser(), lineageId, now);
    }

    /**
     * Révoque toute la lignée : ses refresh tokens sont ensuite rejetés.
     */
    public void revokeLineage(String lineageId) {
        revoke(lineageId, clock.instant());
    }

    /**
     * Logout : révoque la lignée du refresh token présenté s'il appartient à {@code userId}.
     * Un refresh token inconnu ou appartenant à un autre utilisateur ne révoque rien.
     *
     * @return {@code true} si une lignée a été révoquée
     */
    public boolean revokeLineageOf(String value, Long userId) {
        Optional<RefreshToken> token = find(value)
                .filter(t -> userId != null && userId.equals(t.getUser().getId()));
        if (token.isEmpty()) {
            log.debug("Logout with an unknown or foreign refresh token: nothing revoked");
            return false;
        }
        revoke(token.get().getLineageId(), clock.instant());
        return true;
    }

    /**
     * Révoque toutes les lignées de l'utilisateur (réinitialisation du mot de passe).
     */
    public void revokeAllLineages(AuthUser user) {
        Instant now = clock.instant();
        repository.revokeAllOfUser(user.getId(), now);
        repository.deleteUsedOrExpiredOfUser(user.getId(), now);
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }

    private void reuseDetected(String lineageId, Instant now) {
        log.warn("Refresh token reuse detected, revoking lineage {}", lineageId);
        revoke(lineageId, now);
        throw new InvalidRefreshTokenException("Refresh token already used");
    }

    private void revoke(String lineageId, Instant now) {
        repository.revokeLineage(lineageId, now);
        repository.deleteUsedOrExpiredInLineage(lineageId, now);
    }

    private Optional<RefreshToken> find(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return repository.findByTokenHash(hash(value));
    }

    private IssuedRefreshToken issue(AuthUser user, String lineageId, Instant now) {
        byte[] bytes = new byte[VALUE_BYTES];
        secureRandom.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        RefreshToken token = new RefreshToken();
        token.setTokenHash(hash(value));
        token.setUser(user);
        token.setLineageId(lineageId);
        token.setCreatedAt(now);
        token.setExpiresAt(now.plus(refreshTokenTtl));
        repository.save(token);

        return new IssuedRefreshToken(value, user, lineageId, token.getExpiresAt());
    }

    static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * Refresh token tout juste émis : {@link #value()} est la seule copie de la valeur en clair.
     */
    public record IssuedRefreshToken(String value, AuthUser user, String lineageId, Instant expiresAt) {
    }
}
