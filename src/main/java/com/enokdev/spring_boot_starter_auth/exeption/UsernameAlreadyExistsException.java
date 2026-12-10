package com.enokdev.spring_boot_starter_auth.exeption;

/**
 * Inscription refusée : l'identifiant ({@code username}) est déjà celui d'un autre compte (400).
 */
public class UsernameAlreadyExistsException extends RuntimeException {
    public UsernameAlreadyExistsException(String message) {
        super(message);
    }
}
