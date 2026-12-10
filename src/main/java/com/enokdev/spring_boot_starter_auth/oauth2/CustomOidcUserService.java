package com.enokdev.spring_boot_starter_auth.oauth2;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * Connexion OpenID Connect (Google avec ses scopes par défaut, {@code openid} inclus) : mêmes règles que
 * {@link CustomOAuth2UserService}, appliquées aux claims OIDC (id token complété par le userinfo ; Google :
 * claim {@code email_verified} exigé).
 * <p>
 * Le principal retourné est un {@link OidcUserPrincipal} : un {@code OidcUser} portant aussi le compte local,
 * que le gestionnaire de succès utilise pour émettre la paire de tokens.
 */
public class CustomOidcUserService extends OidcUserService {

    private final OAuth2AccountResolver accountResolver;

    public CustomOidcUserService(UserRepository userRepository, IAuthService authService) {
        this.accountResolver = new OAuth2AccountResolver(userRepository, authService);
    }

    @Override
    public OidcUser loadUser(OidcUserRequest userRequest) throws OAuth2AuthenticationException {
        OidcUser oidcUser = super.loadUser(userRequest);
        AuthUser user = accountResolver.resolve(userRequest.getClientRegistration().getRegistrationId(),
                oidcUser.getClaims());
        return OidcUserPrincipal.create(user, oidcUser);
    }
}
