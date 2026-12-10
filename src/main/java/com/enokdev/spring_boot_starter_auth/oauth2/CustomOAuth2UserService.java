package com.enokdev.spring_boot_starter_auth.oauth2;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;

/**
 * Connexion OAuth2 sans OpenID Connect (GitHub, Google sans le scope {@code openid}) : associe l'utilisateur du
 * fournisseur à un compte local, créé à la première connexion. Les connexions OpenID Connect (Google avec ses
 * scopes par défaut) passent par {@link CustomOidcUserService}, avec les mêmes règles.
 * <p>
 * Refus (vers le gestionnaire d'échec, message générique) : e-mail absent, e-mail Google non vérifié, compte
 * désactivé ou verrouillé (un verrouillage échu est levé comme au login), e-mail déjà pris comme identifiant
 * d'un autre compte. Les comptes ne sont jamais liés entre eux.
 */
public class CustomOAuth2UserService extends DefaultOAuth2UserService {

    /** Message renvoyé au client pour tout refus : la cause précise reste dans les logs. */
    public static final String REFUSED = "OAuth2 authentication refused";

    private final OAuth2AccountResolver accountResolver;

    public CustomOAuth2UserService(UserRepository userRepository, IAuthService authService) {
        this.accountResolver = new OAuth2AccountResolver(userRepository, authService);
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        OAuth2User oAuth2User = super.loadUser(userRequest);
        AuthUser user = accountResolver.resolve(userRequest.getClientRegistration().getRegistrationId(),
                oAuth2User.getAttributes());
        return OAuth2UserPrincipal.create(user, oAuth2User.getAttributes());
    }
}
