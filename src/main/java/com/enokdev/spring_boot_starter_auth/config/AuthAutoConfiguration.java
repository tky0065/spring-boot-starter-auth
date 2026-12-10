package com.enokdev.spring_boot_starter_auth.config;

import com.enokdev.spring_boot_starter_auth.controllers.AuthController;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.GlobalExceptionHandler;
import com.enokdev.spring_boot_starter_auth.oauth2.CustomOAuth2UserService;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationFailureHandler;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationSuccessHandler;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.enokdev.spring_boot_starter_auth.services.AuthService;
import com.enokdev.spring_boot_starter_auth.services.EmailService;
import com.enokdev.spring_boot_starter_auth.services.JwtService;
import com.enokdev.spring_boot_starter_auth.services.RefreshTokenService;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.type.AnnotationMetadata;

/**
 * Point d'entrée unique du starter, déclaré dans
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}.
 * <p>
 * Les composants du starter sont importés explicitement (pas de scan de composants) ; les paquets
 * d'entités et de dépôts JPA sont ajoutés aux paquets d'auto-configuration de l'application hôte,
 * ce qui laisse intacts ses propres entités et dépôts (pas d'{@code @EntityScan} ni
 * d'{@code @EnableJpaRepositories} ici).
 */
@AutoConfiguration(beforeName = {
        "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
        "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration"
})
@EnableConfigurationProperties({AuthProperties.class, OAuth2Properties.class})
@Import({
        JwtSecret.class,
        AuthAutoConfiguration.StarterPackages.class,
        SecurityConfig.class,
        JwtAuthFilter.class,
        UserDetailsServiceConfig.class,
        CorsConfig.class,
        WebConfig.class,
        SwaggerConfig.class,
        IPUtils.class,
        JwtService.class,
        RefreshTokenService.class,
        EmailService.class,
        AuthService.class,
        AuthController.class,
        GlobalExceptionHandler.class,
        CustomOAuth2UserService.class,
        OAuth2AuthenticationSuccessHandler.class,
        OAuth2AuthenticationFailureHandler.class
})
public class AuthAutoConfiguration {

    /**
     * Enregistre les paquets d'entités et de dépôts du starter auprès de l'application hôte.
     */
    static class StarterPackages implements ImportBeanDefinitionRegistrar {

        @Override
        public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
            AutoConfigurationPackages.register(registry,
                    AuthUser.class.getPackageName(),
                    UserRepository.class.getPackageName());
        }
    }
}
