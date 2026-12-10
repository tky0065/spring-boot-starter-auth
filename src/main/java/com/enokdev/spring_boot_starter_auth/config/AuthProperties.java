package com.enokdev.spring_boot_starter_auth.config;


import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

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
         * Durée de validité de l'access token JWT.
         * Par défaut : 15 minutes.
         */
        private Duration accessTokenTtl = Duration.ofMinutes(15);

        /**
         * Durée de validité du refresh token, à partir de son émission (ou de sa rotation).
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

