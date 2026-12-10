package com.enokdev.spring_boot_starter_auth.oauth2;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Principal d'une connexion OpenID Connect : un {@link OidcUser} (id token, userinfo, claims) qui porte aussi le
 * compte local, comme {@link OAuth2UserPrincipal}.
 */
public class OidcUserPrincipal extends OAuth2UserPrincipal implements OidcUser {

    private final OidcIdToken idToken;

    private final OidcUserInfo userInfo;

    public OidcUserPrincipal(AuthUser user, OidcUser oidcUser, Collection<? extends GrantedAuthority> authorities) {
        super(user, oidcUser.getClaims(), authorities);
        this.idToken = oidcUser.getIdToken();
        this.userInfo = oidcUser.getUserInfo();
    }

    public static OidcUserPrincipal create(AuthUser user, OidcUser oidcUser) {
        List<GrantedAuthority> authorities = user.getRoles().stream()
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
        return new OidcUserPrincipal(user, oidcUser, authorities);
    }

    @Override
    public Map<String, Object> getClaims() {
        return getAttributes();
    }

    @Override
    public OidcUserInfo getUserInfo() {
        return userInfo;
    }

    @Override
    public OidcIdToken getIdToken() {
        return idToken;
    }
}
