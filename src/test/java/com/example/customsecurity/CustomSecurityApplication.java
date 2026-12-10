package com.example.customsecurity;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.password.NoOpPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Application hôte qui remplace la chaîne de sécurité et l'encodeur de mots de passe du starter.
 */
@SpringBootApplication
public class CustomSecurityApplication {

    @Bean
    SecurityFilterChain hostSecurityFilterChain(HttpSecurity http) throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth.anyRequest().denyAll())
                .build();
    }

    @Bean
    @SuppressWarnings("deprecation")
    PasswordEncoder hostPasswordEncoder() {
        return NoOpPasswordEncoder.getInstance();
    }
}
