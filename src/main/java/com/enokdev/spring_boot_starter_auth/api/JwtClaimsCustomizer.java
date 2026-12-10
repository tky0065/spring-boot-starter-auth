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
 * retirés. Les autres claims, dont {@code iss}, peuvent être ajoutés ou remplacés.
 * <ul>
 *   <li>Les valeurs doivent être sérialisables en JSON (chaînes, nombres, booléens, listes, maps…). Une valeur
 *   {@code null} est acceptée mais le claim est alors absent du token.</li>
 *   <li>Si un customizer lève une exception, modifie ou retire un claim réservé, ou ajoute une valeur non
 *   sérialisable, l'émission échoue avec une
 *   {@link com.enokdev.spring_boot_starter_auth.exeption.AccessTokenIssuanceException AccessTokenIssuanceException}
 *   (détail dans les logs) : la requête répond 500 sans token ; au login aucune lignée n'est ouverte et au refresh
 *   le refresh token présenté n'est pas consommé.</li>
 *   <li>Les customizers sont résolus à chaque émission : ils peuvent dépendre de beans du starter.</li>
 *   <li>Ils ne sont appliqués que par le {@code JwtService} du starter : une application hôte qui déclare son
 *   propre bean {@code JwtService} les contourne.</li>
 * </ul>
 */
@FunctionalInterface
public interface JwtClaimsCustomizer {

    void customize(AuthUser user, Map<String, Object> claims);
}
