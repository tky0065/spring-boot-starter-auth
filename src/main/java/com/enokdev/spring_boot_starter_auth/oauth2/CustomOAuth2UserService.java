package com.enokdev.spring_boot_starter_auth.oauth2;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.EmailAlreadyExistsException;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.util.StringUtils;

import java.util.Optional;
import java.util.Set;

/**
 * Associe l'utilisateur du fournisseur OAuth2 à un compte local (créé à la première connexion).
 * <p>
 * Refus (vers le gestionnaire d'échec, message générique) : e-mail absent, e-mail Google non vérifié, compte
 * désactivé ou verrouillé (un verrouillage échu est levé comme au login), e-mail déjà pris comme identifiant
 * d'un autre compte. Les comptes ne sont jamais liés entre eux.
 */
@Slf4j
public class CustomOAuth2UserService extends DefaultOAuth2UserService {

    /** Message renvoyé au client pour tout refus : la cause précise reste dans les logs. */
    public static final String REFUSED = "OAuth2 authentication refused";

    private final UserRepository userRepository;

    private final IAuthService authService;

    public CustomOAuth2UserService(UserRepository userRepository, IAuthService authService) {
        this.userRepository = userRepository;
        this.authService = authService;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        OAuth2User oAuth2User = super.loadUser(userRequest);

        try {
            return processOAuth2User(userRequest, oAuth2User);
        } catch (AuthenticationException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new InternalAuthenticationServiceException(ex.getMessage(), ex.getCause());
        }
    }

    private OAuth2User processOAuth2User(OAuth2UserRequest userRequest, OAuth2User oAuth2User) {
        String registrationId = userRequest.getClientRegistration().getRegistrationId();
        OAuth2UserInfo oAuth2UserInfo = OAuth2UserInfoFactory.getOAuth2UserInfo(registrationId,
                oAuth2User.getAttributes());

        if (!StringUtils.hasText(oAuth2UserInfo.getEmail())) {
            throw new OAuth2AuthenticationException("Email not found from OAuth2 provider");
        }
        if (AuthProvider.GOOGLE.name().equalsIgnoreCase(registrationId) && !oAuth2UserInfo.isEmailVerified()) {
            throw refused("Google e-mail is not verified");
        }

        Optional<AuthUser> userOptional = userRepository.findByEmailIgnoreCase(oAuth2UserInfo.getEmail());
        AuthUser user;

        if (userOptional.isPresent()) {
            user = userOptional.get();
            if (user.getProvider() != AuthProvider.valueOf(registrationId.toUpperCase())) {
                throw new EmailAlreadyExistsException("Vous êtes déjà inscrit avec " + user.getProvider() +
                        ". Veuillez utiliser votre compte " + user.getProvider() + " pour vous connecter.");
            }
            checkMayLogIn(user);
            user = updateExistingUser(user, oAuth2UserInfo);
        } else {
            user = registerNewUser(userRequest, oAuth2UserInfo);
        }

        return OAuth2UserPrincipal.create(user, oAuth2User.getAttributes());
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

    private AuthUser registerNewUser(OAuth2UserRequest userRequest, OAuth2UserInfo oAuth2UserInfo) {
        String username = availableUsername(oAuth2UserInfo.getEmail());
        AuthUser user = new AuthUser();

        user.setProvider(AuthProvider.valueOf(userRequest.getClientRegistration().getRegistrationId().toUpperCase()));
        user.setProviderId(oAuth2UserInfo.getId());
        // Sujet des access tokens et clé du filtre JWT : l'e-mail, unique, sert d'identifiant.
        user.setUsername(username);
        user.setName(oAuth2UserInfo.getName());
        user.setEmail(oAuth2UserInfo.getEmail());
        user.setImageUrl(oAuth2UserInfo.getImageUrl());
        user.setEnabled(true);
        user.setEmailVerified(oAuth2UserInfo.isEmailVerified());
        user.setRoles(Set.of("USER"));

        return userRepository.save(user);
    }

    private AuthUser updateExistingUser(AuthUser user, OAuth2UserInfo oAuth2UserInfo) {
        if (!StringUtils.hasText(user.getUsername())) {
            // Comptes OAuth2 créés en 1.x sans identifiant : leurs access tokens n'auraient pas de sujet.
            user.setUsername(availableUsername(user.getEmail()));
        }
        user.setName(oAuth2UserInfo.getName());
        user.setImageUrl(oAuth2UserInfo.getImageUrl());
        return userRepository.save(user);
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
        return new OAuth2AuthenticationException(new OAuth2Error("access_denied"), REFUSED);
    }
}
