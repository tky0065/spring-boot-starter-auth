package com.enokdev.spring_boot_starter_auth.controllers;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.dtos.AuthResponse;
import com.enokdev.spring_boot_starter_auth.dtos.ErrorResponse;
import com.enokdev.spring_boot_starter_auth.dtos.RegisterRequest;
import com.enokdev.spring_boot_starter_auth.exeption.EmailAlreadyExistsException;
import com.enokdev.spring_boot_starter_auth.exeption.UsernameAlreadyExistsException;
import com.enokdev.spring_boot_starter_auth.exeption.ValidationException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inscription libre : 400 pour un corps invalide, un e-mail déjà inscrit ou un identifiant déjà pris ; toute autre
 * erreur (dont un {@code JwtClaimsCustomizer} qui échoue) donne un 500 générique, sans compte créé. N'existe que
 * si {@code spring-boot-starter-auth.registration.enabled} vaut {@code true} (valeur par défaut).
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Authentication", description = "Endpoints d'authentification")
public class RegistrationController {

    private final IAuthService authService;

    @PostMapping("/register")
    @Operation(summary = "Inscription : 200, 400 corps invalide / e-mail déjà inscrit / identifiant déjà pris, 500 générique sinon (aucun compte créé)")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest registrationDto) {
        AuthResponse user;
        try {
            user = authService.register(registrationDto);
        } catch (EmailAlreadyExistsException | UsernameAlreadyExistsException | ValidationException e) {
            return ResponseEntity.badRequest().body(new ErrorResponse(e.getMessage()));
        } catch (DataIntegrityViolationException e) {
            // Doublon arrivé entre la vérification préalable et l'insertion (inscriptions concurrentes).
            log.debug("Registration rejected by a unique constraint", e);
            return ResponseEntity.badRequest().body(new ErrorResponse("Email or username already registered"));
        } catch (RuntimeException e) {
            // Erreur de l'hôte ou de l'infrastructure (customizer, e-mail, base) : détail dans les logs seulement.
            log.error("Registration error", e);
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new ErrorResponse("An error occurred during registration"));
        }
        return ResponseEntity.ok(AuthResponse.builder()
                .token(user.getToken())
                .type("Bearer")
                .username(user.getUsername())
                .roles(user.getRoles())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .build());
    }
}
