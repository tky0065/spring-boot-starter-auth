package com.enokdev.spring_boot_starter_auth.services;

import com.enokdev.spring_boot_starter_auth.config.AuthProperties;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.entities.RefreshToken;
import com.enokdev.spring_boot_starter_auth.exeption.InvalidTokenException;
import com.enokdev.spring_boot_starter_auth.repositories.RefreshTokenRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Refresh tokens opaques à rotation (ADR-0001) : ouverture d'une lignée au login, rotation à chaque usage,
 * révocation de la lignée en cas de réutilisation.
 */
@Service
@Slf4j
public class RefreshTokenService {

    private static final int TOKEN_BYTES = 32;

    private final RefreshTokenRepository refreshTokenRepository;
    private final Duration refreshTokenTtl;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository refreshTokenRepository, AuthProperties authProperties) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenTtl = authProperties.getJwt().getRefreshTokenTtl();
    }

    /**
     * Ouvre une nouvelle lignée pour l'utilisateur (login) et renvoie la valeur en clair du refresh token.
     */
    @Transactional
    public String open(AuthUser user) {
        return issue(user, UUID.randomUUID().toString());
    }

    /**
     * Fait tourner le refresh token : l'ancien devient inutilisable, une nouvelle valeur est renvoyée.
     * <p>
     * Réutilisation d'un token déjà utilisé : toute la lignée est révoquée. L'exception n'annule pas
     * cette révocation (pas de rollback).
     *
     * @throws InvalidTokenException si le token est inconnu, expiré, révoqué, réutilisé, ou si le compte n'est pas actif
     */
    @Transactional(noRollbackFor = InvalidTokenException.class)
    public Rotation rotate(String refreshToken) {
        LocalDateTime now = LocalDateTime.now();

        RefreshToken current = refreshTokenRepository.findByTokenHash(hash(refreshToken))
                .orElseThrow(() -> new InvalidTokenException("Invalid refresh token"));

        if (current.getUsedAt() != null) {
            log.warn("Refresh token reuse detected, revoking lineage {}", current.getLineageId());
            revokeLineage(current.getLineageId(), now);
            throw new InvalidTokenException("Refresh token has already been used");
        }

        if (current.getRevokedAt() != null || current.isExpiredAt(now)) {
            throw new InvalidTokenException("Refresh token is expired or revoked");
        }

        AuthUser user = current.getUser();
        if (!user.isEnabled() || !user.isAccountNonLocked()) {
            throw new InvalidTokenException("Account is not active");
        }

        current.setUsedAt(now);
        String next = issue(user, current.getLineageId());
        deleteExpired(current.getLineageId(), now);

        return new Rotation(user, next);
    }

    private String issue(AuthUser user, String lineageId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        refreshTokenRepository.save(RefreshToken.builder()
                .tokenHash(hash(value))
                .user(user)
                .lineageId(lineageId)
                .expiresAt(LocalDateTime.now().plus(refreshTokenTtl))
                .build());
        return value;
    }

    private void revokeLineage(String lineageId, LocalDateTime now) {
        refreshTokenRepository.findByLineageId(lineageId).stream()
                .filter(token -> token.getRevokedAt() == null)
                .forEach(token -> token.setRevokedAt(now));
        deleteExpired(lineageId, now);
    }

    private void deleteExpired(String lineageId, LocalDateTime now) {
        refreshTokenRepository.deleteAll(refreshTokenRepository.findByLineageId(lineageId).stream()
                .filter(token -> token.isExpiredAt(now))
                .toList());
    }

    /** Hash SHA-256 hexadécimal : seule cette forme est stockée. */
    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }

    /**
     * Résultat d'une rotation : l'utilisateur et la nouvelle valeur du refresh token.
     */
    public record Rotation(AuthUser user, String refreshToken) {
    }
}
