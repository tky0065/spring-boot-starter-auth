package com.enokdev.spring_boot_starter_auth.oauth2;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.EmailAlreadyExistsException;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Règles communes aux connexions OAuth2 ({@link CustomOAuth2UserService}) et OpenID Connect
 * ({@link CustomOidcUserService}) : associe les attributs du fournisseur à un compte local, créé à la première
 * connexion.
 * <p>
 * Refus (vers le gestionnaire d'échec, message générique) : e-mail absent, e-mail Google non vérifié, compte
 * désactivé ou verrouillé (un verrouillage échu est levé comme au login), e-mail déjà pris comme identifiant
 * d'un autre compte, e-mail inscrit chez un autre fournisseur. Les comptes ne sont jamais liés entre eux.
 */
@Slf4j
final class OAuth2AccountResolver {

    /** Rôle par défaut de tout nouveau compte, local ou OAuth2. */
    static final String DEFAULT_ROLE = "ROLE_USER";

    /** Rôle donné aux comptes OAuth2 avant la 2.0. */
    private static final String LEGACY_ROLE = "USER";

    private final UserRepository userRepository;

    private final IAuthService authService;

    OAuth2AccountResolver(UserRepository userRepository, IAuthService authService) {
        this.userRepository = userRepository;
        this.authService = authService;
    }

    /**
     * @throws AuthenticationException tout refus, ou erreur inattendue enveloppée
     */
    AuthUser resolve(String registrationId, Map<String, Object> attributes) {
        try {
            return process(registrationId, attributes);
        } catch (AuthenticationException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new InternalAuthenticationServiceException(ex.getMessage(), ex.getCause());
        }
    }

    private AuthUser process(String registrationId, Map<String, Object> attributes) {
        OAuth2UserInfo oAuth2UserInfo = OAuth2UserInfoFactory.getOAuth2UserInfo(registrationId, attributes);

        if (!StringUtils.hasText(oAuth2UserInfo.getEmail())) {
            throw new OAuth2AuthenticationException("Email not found from OAuth2 provider");
        }
        if (AuthProvider.GOOGLE.name().equalsIgnoreCase(registrationId) && !oAuth2UserInfo.isEmailVerified()) {
            throw refused("Google e-mail is not verified");
        }

        Optional<AuthUser> userOptional = userRepository.findByEmailIgnoreCase(oAuth2UserInfo.getEmail());

        if (userOptional.isPresent()) {
            AuthUser user = userOptional.get();
            if (user.getProvider() != AuthProvider.valueOf(registrationId.toUpperCase())) {
                throw new EmailAlreadyExistsException("Vous êtes déjà inscrit avec " + user.getProvider() +
                        ". Veuillez utiliser votre compte " + user.getProvider() + " pour vous connecter.");
            }
            checkMayLogIn(user);
            return updateExistingUser(user, oAuth2UserInfo);
        }
        return registerNewUser(registrationId, oAuth2UserInfo);
    }

    /**
     * Mêmes règles que le login et le refresh : compte actif et non verrouillé, verrouillage échu levé.
     */
    private void checkMayLogIn(AuthUser user) {
        if (!user.isEnabled()) {
            throw refused("account " + user.getId() + " is disabled");
        }
        if (!user.isAccountNonLocked()) {
            authService.unlockWhenTimeExpired(user);
            if (!user.isAccountNonLocked()) {
                throw refused("account " + user.getId() + " is locked");
            }
        }
    }

    private AuthUser registerNewUser(String registrationId, OAuth2UserInfo oAuth2UserInfo) {
        String username = availableUsername(oAuth2UserInfo.getEmail());
        AuthUser user = new AuthUser();

        user.setProvider(AuthProvider.valueOf(registrationId.toUpperCase()));
        user.setProviderId(oAuth2UserInfo.getId());
        // Sujet des access tokens et clé du filtre JWT : l'e-mail, unique, sert d'identifiant.
        user.setUsername(username);
        user.setName(oAuth2UserInfo.getName());
        user.setEmail(oAuth2UserInfo.getEmail());
        user.setImageUrl(oAuth2UserInfo.getImageUrl());
        user.setEnabled(true);
        user.setEmailVerified(oAuth2UserInfo.isEmailVerified());
        user.setRoles(new HashSet<>(Set.of(DEFAULT_ROLE)));

        return userRepository.save(user);
    }

    private AuthUser updateExistingUser(AuthUser user, OAuth2UserInfo oAuth2UserInfo) {
        if (!StringUtils.hasText(user.getUsername())) {
            // Comptes OAuth2 créés en 1.x sans identifiant : leurs access tokens n'auraient pas de sujet.
            user.setUsername(availableUsername(user.getEmail()));
        }
        normaliseLegacyRole(user);
        user.setName(oAuth2UserInfo.getName());
        user.setImageUrl(oAuth2UserInfo.getImageUrl());
        return userRepository.save(user);
    }

    /**
     * Comptes OAuth2 créés avant la 2.0 avec le rôle {@code USER} (sans préfixe) : remplacé par {@code ROLE_USER},
     * le rôle des comptes locaux, pour que {@code hasRole("USER")} vaille quelle que soit l'origine du compte.
     * Les autres rôles ne sont pas touchés.
     */
    private static void normaliseLegacyRole(AuthUser user) {
        if (user.getRoles().contains(LEGACY_ROLE)) {
            Set<String> roles = new HashSet<>(user.getRoles());
            roles.remove(LEGACY_ROLE);
            roles.add(DEFAULT_ROLE);
            user.setRoles(roles);
        }
    }

    /**
     * L'e-mail devient l'identifiant ; s'il est déjà celui d'un autre compte, refus sans lier les comptes.
     */
    private String availableUsername(String email) {
        if (userRepository.existsByUsername(email)) {
            throw refused("the e-mail is already the username of another account");
        }
        return email;
    }

    private static OAuth2AuthenticationException refused(String reason) {
        log.warn("OAuth2 login refused: {}", reason);
        return new OAuth2AuthenticationException(new OAuth2Error("access_denied"), CustomOAuth2UserService.REFUSED);
    }
}
