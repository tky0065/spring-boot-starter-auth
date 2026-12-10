package com.enokdev.spring_boot_starter_auth.entities;

import com.enokdev.spring_boot_starter_auth.oauth2.AuthProvider;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "auth_users")
public class AuthUser {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private String username;

    @Column(nullable = true)  // Rendre nullable pour OAuth2
    private String password;

    @Column(unique = true)
    private String email;

    @Column(nullable = true)
    private String firstName;

    @Column(nullable = true)
    private String lastName;

    @Column(nullable = true)
    private String name;     // Ajout pour OAuth2

    @Column(nullable = true)
    private String imageUrl; // Ajout pour OAuth2

    /**
     * E-mail confirmé : par le lien de confirmation pour un compte local, attesté par le fournisseur pour un compte
     * OAuth2. Exigé au login et au refresh des comptes locaux si
     * {@code registration.require-email-verification} vaut {@code true}.
     */
    private boolean emailVerified = false;

    @Enumerated(EnumType.STRING)
    private AuthProvider provider = AuthProvider.LOCAL; // Ajout pour OAuth2

    private String providerId; // Ajout pour OAuth2

    private LocalDateTime createdAt;
    private LocalDateTime lastLogin;
    /** Interrupteur administrateur : un compte désactivé ne se connecte pas. Vrai à la création. */
    private boolean enabled = true;
    private boolean accountNonLocked = true;

    private int failedAttempts = 0;
    private LocalDateTime lockTime;

    @Column(nullable = true)
    private String resetToken;
    private LocalDateTime resetTokenExpiry;

    @Column(nullable = true)
    private String emailConfirmationToken;

    @OneToMany(mappedBy = "user")
    private List<LoginHistory> loginHistory = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    private Set<String> roles = new HashSet<>();

    /** Compte local (mot de passe), y compris un compte 1.x sans fournisseur enregistré. */
    public boolean isLocal() {
        return this.provider == null || this.provider == AuthProvider.LOCAL;
    }

    public boolean isLocked() {
        return !this.isAccountNonLocked();
    }

    @PrePersist
    public void prePersist() {
        // Garantit que les valeurs obligatoires sont initialisées avant la persistance. `enabled` et
        // `emailVerified` restent ceux décidés par le service (inscription, OAuth2) ou l'application hôte.
        this.accountNonLocked = true;
        this.failedAttempts = 0;
        // Un compte créé par OAuth2 garde son fournisseur ; sinon il passerait pour un compte local.
        if (this.provider == null) {
            this.provider = AuthProvider.LOCAL;
        }
        this.providerId = providerId != null ? providerId : "";

        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }

        if (this.lastLogin == null) {
            this.lastLogin = LocalDateTime.now();
        }

        if (this.roles == null) {
            this.roles = new HashSet<>();
        }

        if (this.loginHistory == null) {
            this.loginHistory = new ArrayList<>();
        }
    }
}
