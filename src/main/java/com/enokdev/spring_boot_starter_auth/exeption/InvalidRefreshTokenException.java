package com.enokdev.spring_boot_starter_auth.exeption;

/**
 * Refresh token inconnu, expiré, révoqué ou réutilisé : la réponse HTTP est 401.
 */
public class InvalidRefreshTokenException extends RuntimeException {
    public InvalidRefreshTokenException(String message) {
        super(message);
    }
}
