package com.enokdev.spring_boot_starter_auth.controllers;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.dtos.AuthResponse;
import com.enokdev.spring_boot_starter_auth.dtos.RegisterRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inscription libre. N'existe que si {@code spring-boot-starter-auth.registration.enabled} vaut {@code true}
 * (valeur par défaut).
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Endpoints d'authentification")
public class RegistrationController {

    private final IAuthService authService;

    @PostMapping("/register")
    @Operation(summary = "Inscription d'un nouvel utilisateur")
    public AuthResponse register(@Valid @RequestBody RegisterRequest registrationDto) {
        AuthResponse user = authService.register(registrationDto);
        return AuthResponse.builder()
                .token(user.getToken())
                .type("Bearer")
                .username(user.getUsername())
                .roles(user.getRoles())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .build();
    }
}
