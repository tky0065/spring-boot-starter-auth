package com.enokdev.spring_boot_starter_auth.oauth2;

import com.enokdev.spring_boot_starter_auth.config.OAuth2Properties;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.services.JwtService;
import com.enokdev.spring_boot_starter_auth.services.RefreshTokenService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.util.Objects;

/**
 * Fin d'une connexion OAuth2 réussie : émet la même paire que le login classique (access token + refresh token
 * ouvrant une nouvelle lignée, ADR-0001) et redirige le navigateur vers {@code oauth2.success-url}, ou vers le
 * {@code redirect_uri} demandé s'il figure dans {@code oauth2.authorized-redirect-uris}.
 * <p>
 * La paire est transmise en paramètres de requête, comme le token en 1.x : {@code token}, {@code refreshToken},
 * {@code expiresIn}, {@code refreshExpiresIn} (mêmes noms et unités que la réponse du login).
 */
public class OAuth2AuthenticationSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private final JwtService jwtService;

    private final RefreshTokenService refreshTokenService;

    private final OAuth2Properties oAuth2Properties;

    public OAuth2AuthenticationSuccessHandler(JwtService jwtService, RefreshTokenService refreshTokenService,
                                              OAuth2Properties oAuth2Properties) {
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.oAuth2Properties = oAuth2Properties;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        String targetUrl = determineTargetUrl(request, response, authentication);

        if (response.isCommitted()) {
            logger.debug("Response has already been committed. Unable to redirect to " + targetUrl);
            return;
        }

        clearAuthenticationAttributes(request);
        getRedirectStrategy().sendRedirect(request, response, targetUrl);
    }

    @Override
    protected String determineTargetUrl(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) {
        String redirectUri = request.getParameter("redirect_uri");

        // Vérifié avant toute émission : aucun token n'est créé pour une redirection refusée.
        if (redirectUri != null && !isAuthorizedRedirectUri(redirectUri)) {
            throw new IllegalArgumentException("Sorry! We've got an Unauthorized Redirect URI and can't proceed with the authentication");
        }

        AuthUser user = resolveUser(authentication);
        String accessToken = jwtService.generateToken(user);
        RefreshTokenService.IssuedRefreshToken refreshToken = refreshTokenService.open(user);

        String targetUrl = redirectUri != null ? redirectUri : oAuth2Properties.getSuccessUrl();
        return UriComponentsBuilder.fromUriString(targetUrl)
                .queryParam("token", accessToken)
                .queryParam("refreshToken", refreshToken.value())
                .queryParam("expiresIn", jwtService.getAccessTokenTtl().toSeconds())
                .queryParam("refreshExpiresIn", refreshTokenService.getRefreshTokenTtl().toSeconds())
                .build().toUriString();
    }

    /**
     * L'utilisateur local est porté par le principal construit par {@link CustomOAuth2UserService}.
     */
    protected AuthUser resolveUser(Authentication authentication) {
        if (authentication.getPrincipal() instanceof OAuth2UserPrincipal principal) {
            return principal.getUser();
        }
        throw new IllegalStateException("OAuth2 principal must be an OAuth2UserPrincipal (built by "
                + "CustomOAuth2UserService), got " + (authentication.getPrincipal() == null ? "null"
                : authentication.getPrincipal().getClass().getName()));
    }

    /**
     * Autorisée seulement si elle a le même schéma, hôte et port qu'une entrée de
     * {@code authorized-redirect-uris} et que son chemin est ce chemin ou un sous-chemin. Sans liste
     * configurée, aucune redirection demandée n'est autorisée (seule {@code success-url} est utilisée).
     */
    private boolean isAuthorizedRedirectUri(String uri) {
        UriComponents requested;
        try {
            requested = UriComponentsBuilder.fromUriString(uri).build();
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (requested.getScheme() == null || requested.getHost() == null || requested.getUserInfo() != null) {
            return false;
        }
        return oAuth2Properties.getAuthorizedRedirectUris().stream()
                .anyMatch(authorized -> matches(requested, authorized));
    }

    private static boolean matches(UriComponents requested, String authorizedUri) {
        UriComponents authorized = UriComponentsBuilder.fromUriString(authorizedUri).build();
        if (!requested.getScheme().equalsIgnoreCase(Objects.toString(authorized.getScheme(), ""))
                || !requested.getHost().equalsIgnoreCase(Objects.toString(authorized.getHost(), ""))
                || port(requested) != port(authorized)) {
            return false;
        }
        String authorizedPath = Objects.toString(authorized.getPath(), "");
        String requestedPath = Objects.toString(requested.getPath(), "");
        if (authorizedPath.isEmpty() || authorizedPath.endsWith("/")) {
            return requestedPath.startsWith(authorizedPath) || (requestedPath + "/").equals(authorizedPath);
        }
        return requestedPath.equals(authorizedPath) || requestedPath.startsWith(authorizedPath + "/");
    }

    private static int port(UriComponents uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : "http".equalsIgnoreCase(uri.getScheme()) ? 80 : -1;
    }
}
