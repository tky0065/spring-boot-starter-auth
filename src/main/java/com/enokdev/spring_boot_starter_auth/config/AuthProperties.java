package com.enokdev.spring_boot_starter_auth.config;


import lombok.Data;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration des propriétés d'authentification pour Spring Boot Starter Auth
 */
@Data
@ConfigurationProperties(prefix = "spring-boot-starter-auth")
public class AuthProperties {
    /**
     * Configuration JWT pour l'authentification
     */
    private final Jwt jwt = new Jwt();

    /**
     * Configuration Swagger pour la documentation API
     */
    private final Swagger swagger = new Swagger();

    /**
     * Configuration de la chaîne de sécurité
     */
    private final Security security = new Security();

    /**
     * Configuration de l'inscription libre
     */
    private final Registration registration = new Registration();

    /**
     * Configuration des liens envoyés par e-mail
     */
    private final Email email = new Email();

    /**
     * Liens envoyés par e-mail.
     */
    @Data
    public static class Email {
        /**
         * Page de l'application cliente vers laquelle pointe le lien de l'e-mail de réinitialisation du mot de passe ;
         * le paramètre {@code token} y est ajouté (encodé). Cette page collecte le nouveau mot de passe et appelle
         * {@code POST /api/auth/reset-password}. Absente ou vide : {@code {app.base-url}/reset-password}.
         */
        private String resetPasswordUrl;
    }

    /**
     * Inscription libre : création d'un compte par n'importe qui via {@code POST /api/auth/register}.
     */
    @Data
    public static class Registration {
        /**
         * Active l'inscription libre (défaut {@code true}, compatible 1.x). À {@code false}, l'endpoint
         * d'inscription n'existe plus, n'est plus public et répond 403.
         * <p>
         * N'affecte pas OAuth2 : si {@code oauth2.enabled} vaut {@code true}, une première connexion
         * via un fournisseur OAuth2 crée toujours le compte.
         */
        private boolean enabled = true;

        /**
         * Exige la confirmation de l'e-mail avant le login et le refresh d'un compte local (défaut {@code true}).
         * Tant que l'e-mail n'est pas confirmé, le login répond 403 (seulement avec le bon mot de passe), le
         * refresh 401, et l'inscription ne renvoie pas d'access token. À {@code false}, un compte est utilisable dès
         * son inscription (comportement 1.x). Les comptes OAuth2 ne sont pas concernés.
         */
        private boolean requireEmailVerification = true;
    }

    /**
     * Configuration de la chaîne de sécurité du starter
     */
    @Data
    public static class Security {
        /**
         * Motifs de chemins publics (accessibles sans access token) ajoutés à ceux du starter,
         * par exemple {@code /api/public/**}.
         */
        private List<String> publicPaths = new ArrayList<>();
    }

    /**
     * Configuration de l'authentification par JWT
     */
    @Data
    public static class Jwt {
        /**
         * Clé secrète (HMAC) pour la signature des tokens JWT, lue comme une chaîne UTF-8.
         * Obligatoire, sans valeur par défaut : au moins 32 octets (256 bits), sinon le démarrage échoue.
         */
        private String secret;

        /**
         * Durée de validité de l'access token (JWT). Par défaut : 15 minutes.
         */
        private Duration accessTokenTtl = Duration.ofMinutes(15);

        /**
         * Durée de validité d'un refresh token, comptée depuis son émission (login ou rotation).
         * Par défaut : 7 jours.
         */
        private Duration refreshTokenTtl = Duration.ofDays(7);
    }

    /**
     * Configuration de Swagger UI pour la documentation de l'API
     */
    @Data
    public static class Swagger {
        /**
         * Titre de la documentation Swagger
         */
        private String title = "Authentication API";

        /**
         * Description de la documentation Swagger
         */
        private String description = "API for authentication management";

        /**
         * Version de l'API documentée par Swagger
         */
        private String version = "1.0";
    }
}

