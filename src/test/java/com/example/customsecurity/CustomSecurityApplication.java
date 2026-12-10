package com.example.customsecurity;

import com.enokdev.spring_boot_starter_auth.api.IEmailService;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.password.NoOpPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Application hôte qui remplace la chaîne de sécurité, l'encodeur de mots de passe et le service d'e-mail du starter.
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
    IEmailService hostEmailService() {
        return new IEmailService() {
            @Override
            public void sendConfirmationEmail(String to, String token) {
            }

            @Override
            public void sendPasswordResetEmail(String to, String token) {
            }

            @Override
            public void sendAccountLockedEmail(String to) {
            }
        };
    }

    @Bean
    @SuppressWarnings("deprecation")
    PasswordEncoder hostPasswordEncoder() {
        return NoOpPasswordEncoder.getInstance();
    }
}
