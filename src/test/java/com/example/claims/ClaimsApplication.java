package com.example.claims;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.api.JwtClaimsCustomizer;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;

import java.util.ArrayList;
import java.util.List;

/**
 * Application hôte qui déclare deux {@link JwtClaimsCustomizer}, volontairement dans l'ordre inverse de leur
 * {@code @Order} : chacun ajoute son nom au claim {@code trail}, qui révèle l'ordre d'application.
 */
@SpringBootApplication
public class ClaimsApplication {

    @Bean
    @Order(2)
    JwtClaimsCustomizer secondCustomizer() {
        return (user, claims) -> trail(claims).add("second");
    }

    @Bean
    @Order(1)
    JwtClaimsCustomizer firstCustomizer() {
        return (user, claims) -> {
            claims.put("tenant", "acme-" + user.getUsername());
            trail(claims).add("first");
        };
    }

    /**
     * Customizer qui dépend d'un service du starter lui-même construit sur {@code JwtService} : ne doit pas
     * créer de dépendance circulaire.
     */
    @Bean
    @Order(3)
    JwtClaimsCustomizer serviceAwareCustomizer(IAuthService authService) {
        return (user, claims) -> claims.put("serviceAware", authService != null);
    }

    @SuppressWarnings("unchecked")
    private static List<String> trail(java.util.Map<String, Object> claims) {
        return (List<String>) claims.computeIfAbsent("trail", key -> new ArrayList<String>());
    }
}
