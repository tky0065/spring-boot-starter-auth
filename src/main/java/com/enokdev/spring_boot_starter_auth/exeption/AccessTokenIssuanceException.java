package com.enokdev.spring_boot_starter_auth.exeption;

/**
 * L'émission d'un access token a échoué : un {@code JwtClaimsCustomizer} a levé une exception, a modifié un claim
 * réservé, ou a ajouté une valeur non sérialisable. Erreur de l'application hôte : la réponse HTTP est un 500
 * générique, le détail (classe du customizer, claim) n'est que dans les logs.
 */
public class AccessTokenIssuanceException extends IllegalStateException {

    public AccessTokenIssuanceException(String message) {
        super(message);
    }

    public AccessTokenIssuanceException(String message, Throwable cause) {
        super(message, cause);
    }
}
