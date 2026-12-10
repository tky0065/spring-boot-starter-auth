package com.enokdev.spring_boot_starter_auth.config;

import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotationMetadata;

import java.nio.charset.StandardCharsets;

/**
 * Règle du secret de signature des JWT : obligatoire, lu comme une chaîne UTF-8, au moins 256 bits (32 octets).
 * <p>
 * Importé par {@link AuthAutoConfiguration} pour vérifier le secret dès l'analyse de la configuration, avant le
 * démarrage du serveur web : l'application hôte échoue alors avec ce message en tête plutôt qu'enfoui sous
 * une erreur de démarrage de Tomcat.
 */
public final class JwtSecret implements ImportBeanDefinitionRegistrar, EnvironmentAware {

    public static final String PROPERTY = "spring-boot-starter-auth.jwt.secret";
    private static final int MIN_BYTES = 32;

    private Environment environment;

    /**
     * Valide le secret et renvoie ses octets.
     *
     * @throws IllegalStateException si le secret est absent, vide ou plus court que 256 bits
     */
    public static byte[] requireValid(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(PROPERTY + " must be set (at least 256 bits / 32 bytes)");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_BYTES) {
            throw new IllegalStateException(PROPERTY + " must be at least 256 bits (32 bytes), got "
                    + bytes.length * 8 + " bits");
        }
        return bytes;
    }

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
        requireValid(environment.getProperty(PROPERTY));
    }
}
