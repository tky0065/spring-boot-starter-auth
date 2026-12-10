package com.enokdev.spring_boot_starter_auth.controllers;

import com.enokdev.spring_boot_starter_auth.dtos.AuthResponse;
import com.enokdev.spring_boot_starter_auth.dtos.ErrorResponse;
import com.enokdev.spring_boot_starter_auth.dtos.LoginHistoryResponse;
import com.enokdev.spring_boot_starter_auth.dtos.LoginRequest;
import com.enokdev.spring_boot_starter_auth.dtos.RefreshRequest;
import com.enokdev.spring_boot_starter_auth.dtos.AuthUserDTO;
import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.dtos.UserProfileUpdateDto;
import com.enokdev.spring_boot_starter_auth.dtos.UserResponse;
import com.enokdev.spring_boot_starter_auth.entities.LoginHistory;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.EmailNotVerifiedException;
import com.enokdev.spring_boot_starter_auth.exeption.InvalidRefreshTokenException;
import com.enokdev.spring_boot_starter_auth.exeption.UserNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Authentication", description = "Endpoints d'authentification")
public class AuthController {

    private final IAuthService authService;


    /**
     * 200 + paire de tokens ; 401 pour de mauvais identifiants ou un utilisateur inconnu (même corps) ;
     * 403 pour un compte inactif, verrouillé ou dont l'e-mail n'est pas confirmé (seulement avec le bon mot de passe) ;
     * 500 générique sinon.
     */
    @PostMapping("/login")
    @Operation(summary = "Login : 200 + paire de tokens, 401 mauvais identifiants, 403 compte inactif, verrouillé ou e-mail non confirmé")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest loginRequest) {
        try {
            log.debug("Processing login request for username: {}", loginRequest.getUsername());
            AuthResponse response = authService.login(loginRequest);
            return ResponseEntity.ok(response);
        } catch (BadCredentialsException e) {
            log.warn("Login failed: Invalid credentials for user: {}", loginRequest.getUsername());
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse("Invalid username or password"));
        } catch (EmailNotVerifiedException e) {
            return ResponseEntity
                    .status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse("Email not verified. Please check your email."));
        } catch (DisabledException e) {
            return ResponseEntity
                    .status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse("Account is not activated. Please check your email."));
        } catch (LockedException e) {
            return ResponseEntity
                    .status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse("Account is locked. Please contact support."));
        } catch (Exception e) {
            log.error("Login error", e);
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new ErrorResponse("An error occurred during login"));
        }
    }




    @PostMapping("/refresh")
    @Operation(summary = "Rotation du refresh token : nouvelle paire access token + refresh token")
    public ResponseEntity<?> refresh(@Valid @RequestBody RefreshRequest refreshRequest) {
        try {
            return ResponseEntity.ok(authService.refresh(refreshRequest.getRefreshToken()));
        } catch (InvalidRefreshTokenException e) {
            log.debug("Refresh rejected: {}", e.getMessage());
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse("Invalid or expired refresh token"));
        }
    }

    @GetMapping("/current-user")
    public ResponseEntity<?> getCurrentUser() {
        try {
            AuthUserDTO currentUser = authService.getCurrentUser();
            return ResponseEntity.ok(currentUser);
        } catch (UserNotFoundException e) {
            log.warn("Attempt to get current user with invalid session");
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse("User session is invalid or expired"));
        } catch (Exception e) {
            log.error("Error retrieving current user", e);
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new ErrorResponse("Error retrieving user information"));
        }
    }



    @PostMapping("/logout")
    @Operation(summary = "Déconnexion : révoque la lignée du refresh token présenté ; l'access token expire seul")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest refreshRequest) {
        authService.logout(refreshRequest.getRefreshToken());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/confirm-email")
    @Operation(summary = "Confirmation de l'e-mail (lien envoyé à l'inscription) : le compte local peut se connecter")
    public ResponseEntity<String> confirmEmail(@RequestParam String token) {
        authService.confirmEmail(token);
        return ResponseEntity.ok("Email confirmed successfully");
    }

    /** Même réponse que le compte existe ou non (pas d'énumération des comptes). */
    static final String FORGOT_PASSWORD_RESPONSE =
            "If an account exists for this email, a password reset link has been sent";

    @PostMapping("/forgot-password")
    @Operation(summary = "Mot de passe oublié : toujours 200 avec le même texte ; l'e-mail ne part que pour un compte local actif")
    public ResponseEntity<String> forgotPassword(@RequestParam String email) {
        authService.initiatePasswordReset(email);
        return ResponseEntity.ok(FORGOT_PASSWORD_RESPONSE);
    }

    @PostMapping("/reset-password")
    public ResponseEntity<String> resetPassword(
            @RequestParam String token,
            @RequestParam @Valid @Size(min = 6) String newPassword) {
        authService.resetPassword(token, newPassword);
        return ResponseEntity.ok("Password reset successfully");
    }

    @PutMapping("/{userId}/profile")
    public ResponseEntity<?> updateProfile(
            @PathVariable Long userId,
            @Valid @RequestBody UserProfileUpdateDto updateDto) {
        if (!isCurrentUser(userId)) {
            return forbidden();
        }
        AuthUser updatedUser = authService.updateProfile(userId, updateDto);
        return ResponseEntity.ok(UserResponse.fromUser(updatedUser));
    }

    @GetMapping("/{userId}/login-history")
    public ResponseEntity<?> getLoginHistory(@PathVariable Long userId) {
        if (!isCurrentUser(userId)) {
            return forbidden();
        }
        List<LoginHistory> history = authService.getLoginHistory(userId);
        return ResponseEntity.ok(LoginHistoryResponse.fromLoginHistory(history));
    }

    /**
     * Un utilisateur n'agit que sur ses propres données : {@code userId} doit être
     * l'identifiant de l'utilisateur authentifié (résolu depuis l'access token).
     */
    private boolean isCurrentUser(Long userId) {
        return userId != null && userId.equals(authService.getCurrentUser().getId());
    }

    private static ResponseEntity<ErrorResponse> forbidden() {
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse("You can only access your own account"));
    }

}
