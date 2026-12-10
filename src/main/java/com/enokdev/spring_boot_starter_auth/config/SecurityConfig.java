package com.enokdev.spring_boot_starter_auth.config;

import com.enokdev.spring_boot_starter_auth.oauth2.CustomOAuth2UserService;
import com.enokdev.spring_boot_starter_auth.oauth2.CustomOidcUserService;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationFailureHandler;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationSuccessHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.ArrayList;
import java.util.List;

/**
 * Chaîne de sécurité et beans d'authentification du starter. Chacun s'efface si l'application hôte
 * déclare un bean du même type ; une chaîne de l'hôte peut réutiliser le bean {@link JwtAuthFilter}.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class SecurityConfig {

    /** Endpoint d'inscription libre, public seulement si {@code registration.enabled} vaut {@code true}. */
    public static final String REGISTER_PATH = "/api/auth/register";

    /**
     * Chemins publics par défaut : flux d'authentification, OAuth2, Swagger et page d'erreur.
     * {@code spring-boot-starter-auth.security.public-paths} y ajoute ceux de l'application hôte.
     */
    public static final List<String> DEFAULT_PUBLIC_PATHS = List.of(
            "/api/auth/login",
            REGISTER_PATH,
            "/api/auth/refresh",
            "/api/auth/confirm-email",
            "/api/auth/forgot-password",
            "/api/auth/reset-password",
            "/oauth2/**",
            "/v3/api-docs",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/error"
    );

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           AuthProperties authProperties,
                                           OAuth2Properties oAuth2Properties,
                                           JwtAuthFilter jwtAuthFilter,
                                           ObjectProvider<CustomOAuth2UserService> customOAuth2UserService,
                                           ObjectProvider<CustomOidcUserService> customOidcUserService,
                                           ObjectProvider<OAuth2AuthenticationSuccessHandler> successHandler,
                                           ObjectProvider<OAuth2AuthenticationFailureHandler> failureHandler,
                                           ObjectProvider<ClientRegistrationRepository> clientRegistrations)
            throws Exception {
        String[] publicPaths = publicPaths(authProperties).toArray(String[]::new);
        boolean registrationEnabled = authProperties.getRegistration().isEnabled();
        RequestMatcher registerMatcher = PathPatternRequestMatcher.withDefaults().matcher(REGISTER_PATH);

        // CORS de l'hôte (bean corsFilter, corsConfigurationSource ou mappings Spring MVC) ; celui du starter
        // est un filtre limité à /api/auth/** placé avant la chaîne (CorsConfig).
        http.cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> {
                    if (!registrationEnabled) {
                        // Inscription désactivée : 403 pour tous, y compris les requêtes anonymes.
                        exceptions.defaultAuthenticationEntryPointFor(
                                new HttpStatusEntryPoint(HttpStatus.FORBIDDEN), registerMatcher);
                    }
                    exceptions.defaultAuthenticationEntryPointFor(
                            new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED), AnyRequestMatcher.INSTANCE);
                })
                .authorizeHttpRequests(auth -> {
                    if (!registrationEnabled) {
                        auth.requestMatchers(registerMatcher).denyAll();
                    }
                    auth.requestMatchers(publicPaths).permitAll().anyRequest().authenticated();
                });

        if (oAuth2Properties.isEnabled()) {
            if (clientRegistrations.stream().findAny().isEmpty()) {
                throw new IllegalStateException("spring-boot-starter-auth.oauth2.enabled=true requires at least one "
                        + "OAuth2 provider: set spring.security.oauth2.client.registration.<provider>.client-id and "
                        + ".client-secret (google, github), or declare a ClientRegistrationRepository bean");
            }
            http.oauth2Login(oauth2 -> oauth2
                    .authorizationEndpoint(endpoint -> endpoint.baseUri("/oauth2/authorize"))
                    .redirectionEndpoint(endpoint -> endpoint.baseUri("/oauth2/callback/*"))
                    .userInfoEndpoint(userInfo -> userInfo
                            .userService(customOAuth2UserService.getObject())
                            .oidcUserService(customOidcUserService.getObject()))
                    .successHandler(successHandler.getObject())
                    .failureHandler(failureHandler.getObject()));
        }

        http.addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /**
     * Chemins publics effectifs : ceux par défaut (sans l'inscription si elle est désactivée)
     * puis ceux de {@code security.public-paths}.
     */
    public static List<String> publicPaths(AuthProperties authProperties) {
        List<String> paths = new ArrayList<>(DEFAULT_PUBLIC_PATHS);
        if (!authProperties.getRegistration().isEnabled()) {
            paths.remove(REGISTER_PATH);
        }
        paths.addAll(authProperties.getSecurity().getPublicPaths());
        return paths;
    }

    @Bean
    @ConditionalOnMissingBean(AuthenticationProvider.class)
    public AuthenticationProvider authenticationProvider(UserDetailsService userDetailsService,
                                                         PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder);
        return authProvider;
    }

    @Bean
    @ConditionalOnMissingBean(PasswordEncoder.class)
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    @ConditionalOnMissingBean(AuthenticationManager.class)
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
