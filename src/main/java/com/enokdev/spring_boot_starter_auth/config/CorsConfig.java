package com.enokdev.spring_boot_starter_auth.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.List;

/**
 * CORS des endpoints du starter ({@code /api/auth/**}), actif seulement si
 * {@code spring-boot-starter-auth.cors.allowed-origins} est défini : sans cette propriété, aucune origine n'est
 * autorisée par le starter.
 * <p>
 * Le filtre ne couvre que les chemins du starter et passe avant la chaîne de sécurité (une requête préalable vers un
 * endpoint protégé y reçoit sa réponse sans token). Les routes de l'application hôte suivent la politique CORS de
 * l'hôte (ADR-0002). L'origine {@code *} n'est acceptée qu'avec {@code allow-credentials=false}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = CorsConfig.ALLOWED_ORIGINS)
public class CorsConfig {

    static final String ALLOWED_ORIGINS = "spring-boot-starter-auth.cors.allowed-origins";
    static final String ALLOW_CREDENTIALS = "spring-boot-starter-auth.cors.allow-credentials";

    /** Chemins couverts par le filtre CORS du starter. */
    public static final String STARTER_PATHS = "/api/auth/**";

    @Value("${spring-boot-starter-auth.cors.allowed-origins}")
    private List<String> allowedOrigins;

    @Value("${spring-boot-starter-auth.cors.allowed-methods:GET,POST,PUT,DELETE,PATCH,OPTIONS}")
    private List<String> allowedMethods;

    @Value("${spring-boot-starter-auth.cors.allowed-headers:Authorization,Content-Type,X-Requested-With,Accept,Origin,Access-Control-Request-Method,Access-Control-Request-Headers}")
    private List<String> allowedHeaders;

    @Value("${spring-boot-starter-auth.cors.exposed-headers:Authorization}")
    private List<String> exposedHeaders;

    @Value("${spring-boot-starter-auth.cors.allow-credentials:true}")
    private boolean allowCredentials;

    @Value("${spring-boot-starter-auth.cors.max-age:3600}")
    private long maxAge;

    @Bean
    @ConditionalOnMissingBean(name = "authStarterCorsFilter")
    public FilterRegistrationBean<CorsFilter> authStarterCorsFilter() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = allowedOrigins.stream().map(String::trim).filter(origin -> !origin.isEmpty()).toList();
        if (origins.contains(CorsConfiguration.ALL)) {
            if (allowCredentials) {
                throw new IllegalStateException(ALLOWED_ORIGINS + "=* cannot be combined with " + ALLOW_CREDENTIALS
                        + "=true (any origin would be allowed with credentials): list the allowed origins, "
                        + "or set " + ALLOW_CREDENTIALS + "=false");
            }
            configuration.addAllowedOrigin(CorsConfiguration.ALL);
        } else {
            // Motifs acceptés, par exemple https://*.example.com
            configuration.setAllowedOriginPatterns(origins);
        }
        configuration.setAllowedMethods(allowedMethods);
        configuration.setAllowedHeaders(allowedHeaders);
        configuration.setExposedHeaders(exposedHeaders);
        configuration.setAllowCredentials(allowCredentials);
        configuration.setMaxAge(maxAge);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration(STARTER_PATHS, configuration);

        FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>(new CorsFilter(source));
        registration.addUrlPatterns("/api/auth/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
