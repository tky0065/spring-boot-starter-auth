package com.enokdev.spring_boot_starter_auth.config;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.api.IEmailService;
import com.enokdev.spring_boot_starter_auth.api.JwtClaimsCustomizer;
import com.enokdev.spring_boot_starter_auth.controllers.AuthController;
import com.enokdev.spring_boot_starter_auth.controllers.RegistrationController;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.GlobalExceptionHandler;
import com.enokdev.spring_boot_starter_auth.oauth2.CustomOAuth2UserService;
import com.enokdev.spring_boot_starter_auth.oauth2.CustomOidcUserService;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationFailureHandler;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationSuccessHandler;
import com.enokdev.spring_boot_starter_auth.repositories.LoginHistoryRepository;
import com.enokdev.spring_boot_starter_auth.repositories.RefreshTokenRepository;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.enokdev.spring_boot_starter_auth.services.AuthService;
import com.enokdev.spring_boot_starter_auth.services.CustomUserDetailsService;
import com.enokdev.spring_boot_starter_auth.services.EmailService;
import com.enokdev.spring_boot_starter_auth.services.JwtService;
import com.enokdev.spring_boot_starter_auth.services.RefreshTokenService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Clock;

/**
 * Point d'entrée unique du starter, déclaré dans
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}.
 * <p>
 * Chaque bean est remplaçable : il n'est créé que si l'application hôte n'en déclare pas un du même type
 * (ou du même nom pour les configurateurs). L'auto-configuration passe avant celles de Spring Security et
 * d'OAuth2 client de Spring Boot, pour que leurs beans par défaut (chaîne de sécurité, utilisateur en
 * mémoire) ne prennent pas la place de ceux du starter.
 * <p>
 * Les paquets d'entités et de dépôts JPA sont ajoutés aux paquets d'auto-configuration de l'application
 * hôte, ce qui laisse intacts ses propres entités et dépôts (pas d'{@code @EntityScan} ni
 * d'{@code @EnableJpaRepositories} ici).
 */
@AutoConfiguration(beforeName = {
        "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
        "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
        "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration",
        "org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration",
        "org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
@EnableConfigurationProperties({AuthProperties.class, OAuth2Properties.class})
@Import({
        JwtSecret.class,
        AuthAutoConfiguration.StarterPackages.class,
        SecurityConfig.class,
        CorsConfig.class,
        SwaggerConfig.class
})
public class AuthAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(JwtService.class)
    public JwtService jwtService(AuthProperties authProperties,
                                 ObjectProvider<JwtClaimsCustomizer> claimsCustomizers) {
        return new JwtService(authProperties, claimsCustomizers);
    }

    @Bean
    @ConditionalOnMissingBean(RefreshTokenService.class)
    public RefreshTokenService refreshTokenService(RefreshTokenRepository refreshTokenRepository,
                                                   AuthProperties authProperties) {
        return new RefreshTokenService(refreshTokenRepository, authProperties.getJwt().getRefreshTokenTtl(),
                Clock.systemUTC());
    }

    @Bean
    @ConditionalOnMissingBean(UserDetailsService.class)
    public UserDetailsService userDetailsService(UserRepository userRepository) {
        return new CustomUserDetailsService(userRepository);
    }

    @Bean
    @ConditionalOnMissingBean(JwtAuthFilter.class)
    public JwtAuthFilter jwtAuthFilter(JwtService jwtService, UserDetailsService userDetailsService) {
        return new JwtAuthFilter(jwtService, userDetailsService);
    }

    /**
     * Le filtre JWT s'exécute dans la chaîne de sécurité ; on empêche Spring Boot de l'enregistrer
     * en plus comme filtre servlet global.
     */
    @Bean
    @ConditionalOnMissingBean(name = "jwtAuthFilterRegistration")
    public FilterRegistrationBean<JwtAuthFilter> jwtAuthFilterRegistration(JwtAuthFilter jwtAuthFilter) {
        FilterRegistrationBean<JwtAuthFilter> registration = new FilterRegistrationBean<>(jwtAuthFilter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    @ConditionalOnMissingBean(IPUtils.class)
    public IPUtils ipUtils() {
        return new IPUtils();
    }

    @Bean
    @ConditionalOnMissingBean(IEmailService.class)
    public EmailService emailService() {
        return new EmailService();
    }

    @Bean
    @ConditionalOnMissingBean(IAuthService.class)
    public AuthService authService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                                   JwtService jwtService, AuthenticationManager authenticationManager,
                                   LoginHistoryRepository loginHistoryRepository, IEmailService emailService,
                                   IPUtils ipUtils, RefreshTokenService refreshTokenService) {
        return new AuthService(userRepository, passwordEncoder, jwtService, authenticationManager,
                loginHistoryRepository, emailService, ipUtils, refreshTokenService);
    }

    @Bean
    @ConditionalOnMissingBean(AuthController.class)
    public AuthController authController(IAuthService authService) {
        return new AuthController(authService);
    }

    @Bean
    @ConditionalOnMissingBean(RegistrationController.class)
    @ConditionalOnBooleanProperty(name = "spring-boot-starter-auth.registration.enabled", matchIfMissing = true)
    public RegistrationController registrationController(IAuthService authService) {
        return new RegistrationController(authService);
    }

    @Bean
    @ConditionalOnMissingBean(GlobalExceptionHandler.class)
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean(name = "authStarterCorsConfigurer")
    public WebMvcConfigurer authStarterCorsConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/**")
                        .allowedOrigins("*")
                        .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                        .allowedHeaders("*")
                        .maxAge(3600);
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean(CustomOAuth2UserService.class)
    public CustomOAuth2UserService customOAuth2UserService(UserRepository userRepository, IAuthService authService) {
        return new CustomOAuth2UserService(userRepository, authService);
    }

    /**
     * Connexions OpenID Connect (Google avec le scope {@code openid}) : mêmes règles que {@link CustomOAuth2UserService}.
     */
    @Bean
    @ConditionalOnMissingBean(CustomOidcUserService.class)
    public CustomOidcUserService customOidcUserService(UserRepository userRepository, IAuthService authService) {
        return new CustomOidcUserService(userRepository, authService);
    }

    @Bean
    @ConditionalOnMissingBean(OAuth2AuthenticationSuccessHandler.class)
    public OAuth2AuthenticationSuccessHandler oAuth2AuthenticationSuccessHandler(JwtService jwtService,
                                                                                 RefreshTokenService refreshTokenService,
                                                                                 OAuth2Properties oAuth2Properties,
                                                                                 OAuth2AuthenticationFailureHandler failureHandler) {
        return new OAuth2AuthenticationSuccessHandler(jwtService, refreshTokenService, oAuth2Properties,
                failureHandler);
    }

    @Bean
    @ConditionalOnMissingBean(OAuth2AuthenticationFailureHandler.class)
    public OAuth2AuthenticationFailureHandler oAuth2AuthenticationFailureHandler(OAuth2Properties oAuth2Properties) {
        return new OAuth2AuthenticationFailureHandler(oAuth2Properties);
    }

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
