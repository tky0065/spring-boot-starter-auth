package com.enokdev.spring_boot_starter_auth.api;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;

import java.util.Map;

/**
 * Point d'extension des claims de l'access token.
 * <p>
 * L'application hôte déclare un ou plusieurs beans de ce type. Chacun est appelé à chaque émission d'un access
 * token (login, refresh, OAuth2), dans l'ordre {@link org.springframework.core.annotation.Order @Order} /
 * {@link org.springframework.core.Ordered Ordered}, avec l'utilisateur et la map mutable des claims, déjà remplie
 * des claims standard du starter ({@code sub}, {@code iss}, {@code iat}, {@code exp}, {@code roles}).
 * <p>
 * Les claims réservés {@code sub}, {@code iat}, {@code exp} et {@code roles} ne doivent être ni modifiés ni
 * retirés : sinon l'émission échoue avec une {@link IllegalStateException} qui nomme le customizer et le claim.
 * Les autres claims, dont {@code iss}, peuvent être ajoutés ou remplacés. Les valeurs ajoutées doivent être
 * sérialisables en JSON.
 */
@FunctionalInterface
public interface JwtClaimsCustomizer {

    void customize(AuthUser user, Map<String, Object> claims);
}
