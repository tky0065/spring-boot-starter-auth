package com.enokdev.spring_boot_starter_auth.oauth2;

import com.enokdev.spring_boot_starter_auth.config.OAuth2Properties;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.AccessTokenIssuanceException;
import com.enokdev.spring_boot_starter_auth.services.JwtService;
import com.enokdev.spring_boot_starter_auth.services.RefreshTokenService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Fin d'une connexion OAuth2 réussie : émet la même paire que le login classique (access token + refresh token
 * ouvrant une nouvelle lignée, ADR-0001) et redirige le navigateur vers {@code oauth2.success-url}.
 * <p>
 * La paire est transmise en paramètres de requête, comme le token en 1.x : {@code token}, {@code refreshToken},
 * {@code expiresIn}, {@code refreshExpiresIn} (mêmes noms et unités que la réponse du login). Ces URL finissent
 * dans l'historique du navigateur et les logs du serveur qui les reçoit : un avertissement est journalisé au
 * démarrage pour toute URL de redirection en {@code http} vers un hôte autre que la boucle locale.
 * <p>
 * <b>Limite connue ({@code redirect_uri})</b> : un paramètre {@code redirect_uri} n'est lu que sur la requête de
 * callback, qui ne porte en pratique que {@code code} et {@code state} renvoyés par le fournisseur ; rien ne le
 * mémorise lors de {@code /oauth2/authorize}. Dans le flux réel, la redirection se fait donc toujours vers
 * {@code success-url}. S'il est présent, il n'est honoré que s'il correspond à une entrée de
 * {@code authorized-redirect-uris} (même schéma, hôte et port ; chemin identique ou sous-chemin ; ni fragment,
 * ni segment {@code ..}) ; sans liste configurée, il est refusé.
 * <p>
 * Tout refus (redirection non autorisée, compte désactivé ou verrouillé, échec d'émission de l'access token
 * par un {@code JwtClaimsCustomizer}) passe par le gestionnaire d'échec, sans
 * émettre de token.
 */
@Slf4j
public class OAuth2AuthenticationSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private static final String AUTHORIZED_REDIRECT_URIS = "spring-boot-starter-auth.oauth2.authorized-redirect-uris";

    private final JwtService jwtService;

    private final RefreshTokenService refreshTokenService;

    private final OAuth2Properties oAuth2Properties;

    private final AuthenticationFailureHandler failureHandler;

    /**
     * @throws IllegalStateException si OAuth2 est activé et qu'une entrée de {@code authorized-redirect-uris}
     *                               n'est pas une URL absolue {@code http(s)} valide
     */
    public OAuth2AuthenticationSuccessHandler(JwtService jwtService, RefreshTokenService refreshTokenService,
                                              OAuth2Properties oAuth2Properties,
                                              AuthenticationFailureHandler failureHandler) {
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.oAuth2Properties = oAuth2Properties;
        this.failureHandler = failureHandler;
        if (oAuth2Properties.isEnabled()) {
            checkConfiguration(oAuth2Properties);
        }
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        String redirectUri = request.getParameter("redirect_uri");
        if (redirectUri != null && !isAuthorizedRedirectUri(redirectUri)) {
            refuse(request, response, "redirect_uri is not in " + AUTHORIZED_REDIRECT_URIS);
            return;
        }
        AuthUser user = resolveUser(authentication);
        if (!user.isEnabled() || !user.isAccountNonLocked()) {
            refuse(request, response, "account " + user.getId() + " is disabled or locked");
            return;
        }

        String targetUrl;
        try {
            targetUrl = tokenRedirect(redirectUri != null ? redirectUri : oAuth2Properties.getSuccessUrl(), user);
        } catch (AccessTokenIssuanceException e) {
            log.error("OAuth2 login: access token issuance failed for user {}", user.getId(), e);
            refuse(request, response, "access token issuance failed");
            return;
        }

        if (response.isCommitted()) {
            logger.debug("Response has already been committed. Unable to redirect");
            return;
        }

        clearAuthenticationAttributes(request);
        getRedirectStrategy().sendRedirect(request, response, targetUrl);
    }

    private String tokenRedirect(String targetUrl, AuthUser user) {
        // Access token d'abord : si un JwtClaimsCustomizer échoue, aucune lignée n'est ouverte.
        String accessToken = jwtService.generateToken(user);
        RefreshTokenService.IssuedRefreshToken refreshToken = refreshTokenService.open(user);
        return UriComponentsBuilder.fromUriString(targetUrl)
                .queryParam("token", accessToken)
                .queryParam("refreshToken", refreshToken.value())
                .queryParam("expiresIn", jwtService.getAccessTokenTtl().toSeconds())
                .queryParam("refreshExpiresIn", refreshTokenService.getRefreshTokenTtl().toSeconds())
                .build().toUriString();
    }

    private void refuse(HttpServletRequest request, HttpServletResponse response, String reason)
            throws IOException, ServletException {
        log.warn("OAuth2 login refused: {}", reason);
        failureHandler.onAuthenticationFailure(request, response,
                new OAuth2AuthenticationException(new OAuth2Error("access_denied"), CustomOAuth2UserService.REFUSED));
    }

    /**
     * L'utilisateur local est porté par le principal construit par {@link CustomOAuth2UserService} ou, en OpenID
     * Connect, par {@link CustomOidcUserService} ({@link OidcUserPrincipal}, sous-type d'{@link OAuth2UserPrincipal}).
     */
    protected AuthUser resolveUser(Authentication authentication) {
        if (authentication.getPrincipal() instanceof OAuth2UserPrincipal principal) {
            return principal.getUser();
        }
        throw new IllegalStateException("OAuth2 principal must be an OAuth2UserPrincipal (built by "
                + "CustomOAuth2UserService or CustomOidcUserService), got " + (authentication.getPrincipal() == null ? "null"
                : authentication.getPrincipal().getClass().getName()));
    }

    private boolean isAuthorizedRedirectUri(String uri) {
        Optional<UriComponents> requested = parseAbsolute(uri);
        return requested.isPresent() && oAuth2Properties.getAuthorizedRedirectUris().stream()
                .map(OAuth2AuthenticationSuccessHandler::parseAbsolute)
                .flatMap(Optional::stream)
                .anyMatch(authorized -> matches(requested.get(), authorized));
    }

    /**
     * URL absolue {@code http(s)} avec hôte, sans identifiants, fragment, antislash ni segment {@code ..}
     * (même encodé).
     */
    private static Optional<UriComponents> parseAbsolute(String uri) {
        if (uri == null || uri.isBlank() || uri.indexOf('\\') >= 0
                || uri.chars().anyMatch(c -> c < 0x20 || c == 0x7f) || !uri.equals(uri.strip())) {
            return Optional.empty();
        }
        UriComponents components;
        try {
            components = UriComponentsBuilder.fromUriString(uri.trim()).build();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        String scheme = components.getScheme();
        String path = Objects.toString(components.getPath(), "").toLowerCase(Locale.ROOT);
        boolean valid = scheme != null
                && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                && components.getHost() != null && !components.getHost().isEmpty()
                && components.getUserInfo() == null
                && components.getFragment() == null
                && !path.contains("%2e")
                && List.of(path.split("/")).stream().noneMatch(".."::equals);
        return valid ? Optional.of(components) : Optional.empty();
    }

    private static boolean matches(UriComponents requested, UriComponents authorized) {
        if (!requested.getScheme().equalsIgnoreCase(authorized.getScheme())
                || !requested.getHost().equalsIgnoreCase(authorized.getHost())
                || port(requested) != port(authorized)) {
            return false;
        }
        String authorizedPath = Objects.toString(authorized.getPath(), "");
        String requestedPath = Objects.toString(requested.getPath(), "");
        if (authorizedPath.endsWith("/")) {
            authorizedPath = authorizedPath.substring(0, authorizedPath.length() - 1);
        }
        return authorizedPath.isEmpty() || requestedPath.equals(authorizedPath)
                || requestedPath.startsWith(authorizedPath + "/");
    }

    private static int port(UriComponents uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private static void checkConfiguration(OAuth2Properties properties) {
        for (String uri : properties.getAuthorizedRedirectUris()) {
            UriComponents parsed = parseAbsolute(uri).orElseThrow(() -> new IllegalStateException(
                    AUTHORIZED_REDIRECT_URIS + " contains '" + uri + "': each entry must be an absolute http(s) "
                            + "URL with a host, without user info, fragment or '..' segment"));
            warnIfPlainHttp(uri, parsed);
        }
        String successUrl = properties.getSuccessUrl();
        if (successUrl != null) {
            parseAbsolute(successUrl).ifPresent(parsed -> warnIfPlainHttp(successUrl, parsed));
        }
    }

    private static void warnIfPlainHttp(String uri, UriComponents parsed) {
        if ("http".equalsIgnoreCase(parsed.getScheme()) && !isLoopback(parsed.getHost())) {
            log.warn("OAuth2 redirect URL {} uses plain http on a non-loopback host: access and refresh tokens "
                    + "travel in its query string and can be intercepted. Use https.", uri);
        }
    }

    private static boolean isLoopback(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("localhost") || h.endsWith(".localhost") || h.startsWith("127.")
                || h.equals("[::1]") || h.equals("::1");
    }
}
