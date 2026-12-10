package com.enokdev.spring_boot_starter_auth.api;

import com.enokdev.spring_boot_starter_auth.dtos.AuthResponse;
import com.enokdev.spring_boot_starter_auth.dtos.LoginRequest;
import com.enokdev.spring_boot_starter_auth.dtos.RegisterRequest;
import com.enokdev.spring_boot_starter_auth.dtos.AuthUserDTO;
import com.enokdev.spring_boot_starter_auth.dtos.UserProfileUpdateDto;
import com.enokdev.spring_boot_starter_auth.entities.LoginHistory;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;

import java.util.List;

public interface IAuthService {
    AuthResponse register(RegisterRequest request);
    AuthResponse login(LoginRequest request);

    /**
     * Rotation : échange un refresh token valide contre une nouvelle paire access token + refresh token.
     *
     * @throws com.enokdev.spring_boot_starter_auth.exeption.InvalidRefreshTokenException si le refresh token
     *         est inconnu, expiré, révoqué ou réutilisé (sa lignée est alors révoquée), ou si l'utilisateur
     *         est désactivé ou verrouillé
     */
    AuthResponse refresh(String refreshToken);
    AuthUserDTO getCurrentUser();
    /**
     * Logout : révoque la lignée du refresh token présenté s'il appartient à l'utilisateur authentifié
     * (sinon aucun effet). L'access token n'est pas invalidé : il expire seul (ADR-0001).
     */
    void logout(String refreshToken);

    void  confirmEmail(String token);

    /**
     * Lance la réinitialisation du mot de passe. Ne doit pas révéler si un compte existe : aucune exception pour un
     * e-mail inconnu ni pour un échec d'envoi. L'implémentation par défaut n'envoie l'e-mail qu'à un compte local actif.
     */
    void initiatePasswordReset(String email);

    /**
     * Réinitialise le mot de passe et révoque toutes les lignées de l'utilisateur.
     */
    void resetPassword(String token, String newPassword);
    AuthUser updateProfile(Long userId, UserProfileUpdateDto updateDto);
    void recordLoginAttempt(String email, boolean success);
    List<LoginHistory> getLoginHistory(Long userId);


    void unlockWhenTimeExpired(AuthUser user);
}
