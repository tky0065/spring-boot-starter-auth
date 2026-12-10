package com.enokdev.spring_boot_starter_auth.exeption;

import org.springframework.security.authentication.AccountStatusException;

/**
 * Login refusé : mot de passe correct, mais l'e-mail d'un compte local n'est pas encore confirmé alors que
 * {@code spring-boot-starter-auth.registration.require-email-verification} vaut {@code true}.
 */
public class EmailNotVerifiedException extends AccountStatusException {
    public EmailNotVerifiedException(String message) {
        super(message);
    }
}
