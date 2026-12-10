package com.enokdev.spring_boot_starter_auth.dtos;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthResponse {

    private Long id;
    /** Access token (JWT). */
    private String token;
    /** Refresh token opaque, à présenter à {@code POST /api/auth/refresh}. */
    private String refreshToken;
    /** Durée de validité de l'access token, en secondes. */
    private Long expiresIn;
    /** Durée de validité du refresh token, en secondes. */
    private Long refreshExpiresIn;
    private String type = "Bearer";
    private String email;
    private String firstName;
    private String lastName;
    private String username;

    private Set<String> roles;
    private String message;

    public static Object fromUser(AuthUser updatedUser) {
        return null;
    }
}