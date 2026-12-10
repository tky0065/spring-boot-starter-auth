package com.example.host;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.config.OAuth2Properties;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.AccessTokenIssuanceException;
import com.enokdev.spring_boot_starter_auth.oauth2.AuthProvider;
import com.enokdev.spring_boot_starter_auth.oauth2.CustomOAuth2UserService;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationFailureHandler;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationSuccessHandler;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2UserPrincipal;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.enokdev.spring_boot_starter_auth.services.JwtService;
import com.enokdev.spring_boot_starter_auth.services.RefreshTokenService;
import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Connexion OAuth2 : après le succès, la même paire access token + refresh token que le login classique,
 * avec ouverture d'une lignée. Les propriétés OAuth2 1.x fonctionnent sur Spring Boot 4.
 */
@SpringBootTest(classes = HostApplication.class, properties = {
        "spring-boot-starter-auth.oauth2.enabled=true",
        "spring-boot-starter-auth.oauth2.success-url=http://localhost:3000/oauth2/redirect",
        "spring-boot-starter-auth.oauth2.failure-url=/login?error=oauth2-failed",
        "spring-boot-starter-auth.oauth2.authorized-redirect-uris=http://localhost:3000/oauth2/redirect,https://app.example.com/callback",
        "spring-boot-starter-auth.jwt.access-token-ttl=5m",
        "spring-boot-starter-auth.jwt.refresh-token-ttl=2d",
        "spring.security.oauth2.client.registration.google.client-id=google-client",
        "spring.security.oauth2.client.registration.google.client-secret=google-secret",
        "spring.security.oauth2.client.registration.google.scope=email,profile",
        "spring.security.oauth2.client.registration.google.redirect-uri={baseUrl}/oauth2/callback/{registrationId}",
        "spring.security.oauth2.client.registration.github.client-id=github-client",
        "spring.security.oauth2.client.registration.github.client-secret=github-secret",
        "spring.security.oauth2.client.registration.github.scope=user:email,read:user",
        "spring.security.oauth2.client.registration.github.redirect-uri={baseUrl}/oauth2/callback/{registrationId}"
})
@AutoConfigureMockMvc
class OAuth2LoginTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    OAuth2AuthenticationSuccessHandler successHandler;

    @Autowired
    UserRepository userRepository;

    @Autowired
    ClientRegistrationRepository clientRegistrations;

    @Autowired
    OAuth2AuthenticationFailureHandler failureHandler;

    @Autowired
    IAuthService authService;

    @Autowired
    RefreshTokenService refreshTokenService;

    @Autowired
    OAuth2Properties oAuth2Properties;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Value("${spring-boot-starter-auth.jwt.secret}")
    String secret;

    AuthUser user;

    @BeforeEach
    void createOAuth2User() {
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        userRepository.deleteAll();
        AuthUser oauthUser = new AuthUser();
        oauthUser.setUsername("dora");
        oauthUser.setEmail("dora@example.com");
        oauthUser.setName("Dora");
        oauthUser.setProvider(AuthProvider.GOOGLE);
        oauthUser.setProviderId("google-sub-1");
        oauthUser.setEnabled(true);
        oauthUser.setEmailVerified(true);
        oauthUser.setRoles(Set.of("ROLE_USER"));
        user = userRepository.save(oauthUser);
    }

    @Test
    void newOAuth2UserGetsTheSameRoleAsALocalAccount() throws Exception {
        Map<String, String> params = redirectParams(callback("github", GITHUB_USERINFO,
                githubUser("erin@example.com")));

        assertThat(userRepository.findByEmail("erin@example.com").orElseThrow().getRoles())
                .containsExactly("ROLE_USER");
        assertThat(rolesClaim(params.get("token"))).containsExactly("ROLE_USER");
        assertHasRoleUser(params.get("token"));
    }

    @Test
    void oauth2PrincipalAuthoritiesAreTheStoredRoles() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer provider = MockRestServiceServer.bindTo(restTemplate).build();
        provider.expect(requestTo(GOOGLE_USERINFO))
                .andRespond(withSuccess(googleUser(true), MediaType.APPLICATION_JSON));
        CustomOAuth2UserService userService = new CustomOAuth2UserService(userRepository, authService);
        userService.setRestOperations(restTemplate);
        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                "provider-access-token", Instant.now(), Instant.now().plusSeconds(60));

        OAuth2User principal = userService.loadUser(
                new OAuth2UserRequest(clientRegistrations.findByRegistrationId("google"), accessToken));

        assertThat(principal.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_USER");
    }

    /**
     * Comptes OAuth2 créés avant la 2.0 avec le rôle {@code USER} : normalisés en {@code ROLE_USER} à leur
     * prochaine connexion, leurs autres rôles inchangés.
     */
    @Test
    void legacyUserRoleIsNormalisedAtNextOAuth2Login() throws Exception {
        user.setRoles(new java.util.HashSet<>(Set.of("USER", "ROLE_ADMIN")));
        userRepository.save(user);

        Map<String, String> params = redirectParams(callback("google", GOOGLE_USERINFO, googleUser(true)));

        assertThat(userRepository.findByEmail("dora@example.com").orElseThrow().getRoles())
                .containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
        assertThat(rolesClaim(params.get("token"))).containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
        assertHasRoleUser(params.get("token"));
    }

    @Test
    void localAccountAlsoHasRoleUser() throws Exception {
        AuthUser local = new AuthUser();
        local.setUsername("carol");
        local.setEmail("carol@example.com");
        local.setPassword(passwordEncoder.encode("Carol-password1"));
        local.setProvider(AuthProvider.LOCAL);
        local.setEnabled(true);
        local.setEmailVerified(true);
        local.setRoles(Set.of("ROLE_USER"));
        userRepository.save(local);

        String token = JsonPath.read(mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"carol\",\"password\":\"Carol-password1\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.token");

        assertHasRoleUser(token);
    }

    @SuppressWarnings("unchecked")
    private java.util.List<Object> rolesClaim(String token) {
        return Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .get("roles", java.util.List.class);
    }

    /** {@code hasRole("USER")} : l'access token donne l'autorité {@code ROLE_USER}. */
    private void assertHasRoleUser(String token) throws Exception {
        mockMvc.perform(get("/api/custom/has-role-user").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(MockMvcResultMatchers.content().string("true"));
    }

    @Test
    void successRedirectsWithAccessTokenRefreshTokenAndLifetimes() throws Exception {
        UriComponents redirect = succeed(new MockHttpServletRequest("GET", "/oauth2/callback/google"));

        assertThat(redirect.toUriString()).startsWith("http://localhost:3000/oauth2/redirect?");
        Map<String, String> params = redirect.getQueryParams().toSingleValueMap();
        assertThat(params.get("token")).isNotBlank();
        assertThat(params.get("refreshToken")).isNotBlank();
        assertThat(params.get("expiresIn")).isEqualTo("300");
        assertThat(params.get("refreshExpiresIn")).isEqualTo("172800");

        Claims claims = Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(params.get("token"))
                .getPayload();
        assertThat(claims.getSubject()).isEqualTo("dora");
    }

    @Test
    void successOpensALineageWhoseRefreshTokenWorksOnRefresh() throws Exception {
        String refreshToken = succeed(new MockHttpServletRequest("GET", "/oauth2/callback/google"))
                .getQueryParams().getFirst("refreshToken");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT lineage_id) FROM refresh_tokens", Integer.class)).isEqualTo(1);

        mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(blankOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(blankOrNullString())))
                .andExpect(jsonPath("$.username").value("dora"));
    }

    @Test
    void twoSuccessesOpenIndependentLineages() throws Exception {
        succeed(new MockHttpServletRequest("GET", "/oauth2/callback/google"));
        succeed(new MockHttpServletRequest("GET", "/oauth2/callback/google"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT lineage_id) FROM refresh_tokens", Integer.class)).isEqualTo(2);
    }

    @Test
    void authorizedRedirectUriIsHonoured() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/callback/google");
        request.setParameter("redirect_uri", "https://app.example.com/callback/done");

        UriComponents redirect = succeed(request);

        assertThat(redirect.toUriString()).startsWith("https://app.example.com/callback/done?");
        assertThat(redirect.getQueryParams().getFirst("refreshToken")).isNotBlank();
    }

    @Test
    void authorizedRedirectUriIsNormalised() throws Exception {
        for (String uri : new String[]{
                "HTTPS://APP.EXAMPLE.COM/callback",
                "https://app.example.com:443/callback",
                "https://app.example.com/callback/",
                "http://localhost:3000/oauth2/redirect?from=x"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/callback/google");
            request.setParameter("redirect_uri", uri);

            assertThat(succeed(request).getQueryParams().getFirst("refreshToken")).as(uri).isNotBlank();
        }
    }

    @Test
    void unauthorizedRedirectUriGoesToFailureUrlWithoutIssuingTokens() throws Exception {
        for (String uri : new String[]{
                "https://evil.example.com/steal",
                "http://localhost:3000.evil.com/oauth2/redirect",
                "http://localhost:3000@evil.com/oauth2/redirect",
                "https://app.example.com/callbackevil",
                "https://app.example.com:8443/callback",
                "http://app.example.com/callback",
                "//app.example.com/callback",
                "app.example.com/callback",
                "https://app.example.com/callback#frag",
                "https://app.example.com/callback/../admin",
                "https://app.example.com/callback/%2e%2e/admin",
                "https://app.example.com/callback/%2E%2E/admin",
                "not a uri"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/callback/google");
            request.setParameter("redirect_uri", uri);

            assertRefused(respond(request, principal(user)));
        }
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void withoutAuthorizedRedirectUrisNoRequestedRedirectIsAccepted() throws Exception {
        OAuth2Properties properties = new OAuth2Properties();
        properties.setFailureUrl("/login?error=oauth2-failed");
        OAuth2AuthenticationSuccessHandler handler = new OAuth2AuthenticationSuccessHandler(null, null, properties,
                new OAuth2AuthenticationFailureHandler(properties));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/callback/google");
        request.setParameter("redirect_uri", "http://localhost:3000/oauth2/redirect");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response,
                new OAuth2AuthenticationToken(principal(user), Set.of(), "google"));

        assertRefused(response);
    }

    @Test
    void accessTokenIssuanceFailureGoesToFailureUrlWithoutOpeningALineage() throws Exception {
        JwtService failingJwtService = Mockito.mock(JwtService.class);
        Mockito.when(failingJwtService.generateToken(Mockito.any()))
                .thenThrow(new AccessTokenIssuanceException("customizer failed"));
        OAuth2AuthenticationSuccessHandler handler = new OAuth2AuthenticationSuccessHandler(failingJwtService,
                refreshTokenService, oAuth2Properties, failureHandler);
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(new MockHttpServletRequest("GET", "/oauth2/callback/google"), response,
                new OAuth2AuthenticationToken(principal(user), Set.of(), "google"));

        assertRefused(response);
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void disabledOrLockedUserReachingTheSuccessHandlerGetsNoTokens() throws Exception {
        user.setEnabled(false);
        assertRefused(respond(new MockHttpServletRequest("GET", "/oauth2/callback/google"), principal(user)));

        user.setEnabled(true);
        user.setAccountNonLocked(false);
        user.setLockTime(LocalDateTime.now());
        assertRefused(respond(new MockHttpServletRequest("GET", "/oauth2/callback/google"), principal(user)));

        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void disabledUserIsRefusedAtLogin() throws Exception {
        user.setEnabled(false);
        userRepository.save(user);

        assertRefused(callback("google", GOOGLE_USERINFO, googleUser(true)));
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void lockedUserIsRefusedAtLogin() throws Exception {
        user.setAccountNonLocked(false);
        user.setLockTime(LocalDateTime.now().minusHours(1));
        userRepository.save(user);

        assertRefused(callback("google", GOOGLE_USERINFO, googleUser(true)));
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void expiredLockIsLiftedAtLoginLikeTheClassicLogin() throws Exception {
        user.setAccountNonLocked(false);
        user.setLockTime(LocalDateTime.now().minusHours(25));
        userRepository.save(user);

        Map<String, String> params = redirectParams(callback("google", GOOGLE_USERINFO, googleUser(true)));

        assertThat(params.get("refreshToken")).isNotBlank();
        assertThat(userRepository.findByEmail("dora@example.com").orElseThrow().isAccountNonLocked()).isTrue();
    }

    @Test
    void newUserWhoseEmailIsAlreadyAUsernameIsRefusedWithoutLinkingAccounts() throws Exception {
        AuthUser local = new AuthUser();
        local.setUsername("erin@example.com");
        local.setEmail("someone-else@example.com");
        local.setPassword("x");
        userRepository.save(local);

        assertRefused(callback("github", GITHUB_USERINFO, githubUser("erin@example.com")));

        assertThat(userRepository.findByEmail("erin@example.com")).isEmpty();
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void legacyUserWithoutUsernameWhoseEmailIsTakenAsUsernameIsRefused() throws Exception {
        user.setUsername(null);
        userRepository.save(user);
        AuthUser local = new AuthUser();
        local.setUsername("dora@example.com");
        local.setEmail("other@example.com");
        local.setPassword("x");
        userRepository.save(local);

        assertRefused(callback("google", GOOGLE_USERINFO, googleUser(true)));
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void legacyUserWithoutUsernameGetsItsEmailAsUsername() throws Exception {
        user.setUsername(null);
        userRepository.save(user);

        Map<String, String> params = redirectParams(callback("google", GOOGLE_USERINFO, googleUser(true)));

        assertThat(userRepository.findByEmail("dora@example.com").orElseThrow().getUsername())
                .isEqualTo("dora@example.com");
        mockMvc.perform(get("/api/auth/current-user").header("Authorization", "Bearer " + params.get("token")))
                .andExpect(status().isOk());
    }

    @Test
    void googleUserWithUnverifiedOrMissingEmailVerificationIsRefused() throws Exception {
        userRepository.deleteAll();

        assertRefused(callback("google", GOOGLE_USERINFO, googleUser(false)));
        assertRefused(callback("google", GOOGLE_USERINFO, """
                {"sub": "google-sub-1", "name": "Dora", "email": "dora@example.com"}"""));

        assertThat(userRepository.count()).isZero();
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void newGoogleUserHasAVerifiedEmail() throws Exception {
        userRepository.deleteAll();

        redirectParams(callback("google", GOOGLE_USERINFO, googleUser(true)));

        AuthUser dora = userRepository.findByEmail("dora@example.com").orElseThrow();
        assertThat(dora.isEmailVerified()).isTrue();
        assertThat(dora.getProvider()).isEqualTo(AuthProvider.GOOGLE);
    }

    @Test
    void emailMatchIgnoresCase() throws Exception {
        redirectParams(callback("google", GOOGLE_USERINFO, """
                {"sub": "google-sub-1", "name": "Dora", "email": "Dora@Example.com", "email_verified": true}"""));

        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void localRegistrationStillStartsWithAnUnverifiedEmail() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"username":"carol","email":"carol@example.com","password":"Carol-password1",
                         "firstName":"Carol","lastName":"Doe"}"""))
                .andExpect(status().isOk());

        AuthUser carol = userRepository.findByUsername("carol").orElseThrow();
        assertThat(carol.isEmailVerified()).isFalse();
        assertThat(carol.getProvider()).isEqualTo(AuthProvider.LOCAL);
    }

    @Test
    void authorizationEndpointRedirectsToProviderWithStarterCallback() throws Exception {
        mockMvc.perform(get("/oauth2/authorize/google"))
                .andExpect(status().is3xxRedirection())
                .andExpect(MockMvcResultMatchers.header().string("Location", startsWith("https://accounts.google.com/")))
                .andExpect(MockMvcResultMatchers.header().string("Location",
                        org.hamcrest.Matchers.containsString("redirect_uri=http://localhost/oauth2/callback/google")));

        mockMvc.perform(get("/oauth2/authorize/github"))
                .andExpect(status().is3xxRedirection())
                .andExpect(MockMvcResultMatchers.header().string("Location", startsWith("https://github.com/login/oauth/authorize")));
    }

    @Test
    void protectedEndpointsStillAnswer401InsteadOfRedirectingToLogin() throws Exception {
        mockMvc.perform(get("/api/auth/current-user")).andExpect(status().isUnauthorized());
    }

    @Test
    void newGithubUserGetsAPairUsableOnProtectedEndpointsAndRefresh() throws Exception {
        Map<String, String> params = redirectParams(callback("github", GITHUB_USERINFO,
                githubUser("erin@example.com")));

        AuthUser erin = userRepository.findByEmail("erin@example.com").orElseThrow();
        assertThat(erin.getProvider()).isEqualTo(AuthProvider.GITHUB);
        assertThat(erin.getProviderId()).isEqualTo("5000000000");
        assertThat(erin.getUsername()).isEqualTo("erin@example.com");

        mockMvc.perform(get("/api/auth/current-user").header("Authorization", "Bearer " + params.get("token")))
                .andExpect(status().isOk());

        String body = mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + params.get("refreshToken") + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(erin.getUsername()))
                .andReturn().getResponse().getContentAsString();

        mockMvc.perform(get("/api/auth/current-user")
                        .header("Authorization", "Bearer " + JsonPath.read(body, "$.token")))
                .andExpect(status().isOk());
    }

    @Test
    void returningGoogleUserKeepsItsAccountAndGetsANewLineage() throws Exception {
        redirectParams(callback("google", GOOGLE_USERINFO, googleUser(true)));
        Map<String, String> params = redirectParams(callback("google", GOOGLE_USERINFO, googleUser(true)));

        assertThat(userRepository.count()).isEqualTo(1);
        assertThat(userRepository.findByEmail("dora@example.com").orElseThrow().getName()).isEqualTo("Dora D.");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT lineage_id) FROM refresh_tokens", Integer.class)).isEqualTo(2);
        mockMvc.perform(get("/api/auth/current-user").header("Authorization", "Bearer " + params.get("token")))
                .andExpect(status().isOk());
    }

    private static final String GOOGLE_USERINFO = "https://www.googleapis.com/oauth2/v3/userinfo";
    private static final String GITHUB_USERINFO = "https://api.github.com/user";

    private static String googleUser(boolean emailVerified) {
        return """
                {"sub": "google-sub-1", "name": "Dora D.", "email": "dora@example.com",
                 "email_verified": %s, "picture": "https://example.com/dora.png"}""".formatted(emailVerified);
    }

    /** id au-delà d'un int : désérialisé en Long. */
    private static String githubUser(String email) {
        return """
                {"id": 5000000000, "login": "erin-gh", "name": "Erin", "email": "%s",
                 "avatar_url": "https://avatars.example.com/erin"}""".formatted(email);
    }

    /**
     * Rejoue la fin du flux OAuth2 sans réseau, comme le filtre de login : le service utilisateur du starter
     * interroge le userinfo simulé du fournisseur, puis le gestionnaire de succès émet la paire ; un refus
     * passe par le gestionnaire d'échec.
     */
    private MockHttpServletResponse callback(String registrationId, String userInfoUri, String userInfoJson)
            throws Exception {
        RestTemplate restTemplate = new RestTemplate();
        restTemplate.setErrorHandler(new OAuth2ErrorResponseErrorHandler());
        MockRestServiceServer provider = MockRestServiceServer.bindTo(restTemplate).build();
        provider.expect(requestTo(userInfoUri))
                .andExpect(header("Authorization", "Bearer provider-access-token"))
                .andRespond(withSuccess(userInfoJson, MediaType.APPLICATION_JSON));
        CustomOAuth2UserService userService = new CustomOAuth2UserService(userRepository, authService);
        userService.setRestOperations(restTemplate);

        ClientRegistration registration = clientRegistrations.findByRegistrationId(registrationId);
        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                "provider-access-token", Instant.now(), Instant.now().plusSeconds(60));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/callback/" + registrationId);
        MockHttpServletResponse response = new MockHttpServletResponse();
        OAuth2User principal;
        try {
            principal = userService.loadUser(new OAuth2UserRequest(registration, accessToken));
        } catch (AuthenticationException e) {
            failureHandler.onAuthenticationFailure(request, response, e);
            return response;
        } finally {
            provider.verify();
        }
        successHandler.onAuthenticationSuccess(request, response,
                new OAuth2AuthenticationToken(principal, principal.getAuthorities(), registrationId));
        return response;
    }

    @Test
    void failureRedirectNeverExposesTheUnderlyingReason() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        failureHandler.onAuthenticationFailure(request, response,
                new org.springframework.security.authentication.InternalAuthenticationServiceException(
                        "could not execute statement; constraint [UK_USERNAME]; already registered with GOOGLE"));

        assertRefused(response);
        assertThat(response.getRedirectedUrl())
                .doesNotContain("constraint")
                .doesNotContain("GOOGLE")
                .endsWith("error=" + org.springframework.web.util.UriUtils.encodeQueryParam(
                        com.enokdev.spring_boot_starter_auth.oauth2.CustomOAuth2UserService.REFUSED,
                        java.nio.charset.StandardCharsets.UTF_8));
    }

    private static Map<String, String> redirectParams(MockHttpServletResponse response) {
        assertThat(response.getRedirectedUrl()).startsWith("http://localhost:3000/oauth2/redirect");
        return UriComponentsBuilder.fromUriString(response.getRedirectedUrl()).build()
                .getQueryParams().toSingleValueMap();
    }

    private static void assertRefused(MockHttpServletResponse response) {
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl())
                .startsWith("/login?error=oauth2-failed&error=")
                .doesNotContain("token");
    }

    private int refreshTokenCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Integer.class);
    }

    private static OAuth2UserPrincipal principal(AuthUser user) {
        return OAuth2UserPrincipal.create(user,
                Map.of("sub", "google-sub-1", "email", "dora@example.com", "name", "Dora"));
    }

    private MockHttpServletResponse respond(MockHttpServletRequest request, OAuth2UserPrincipal principal)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        successHandler.onAuthenticationSuccess(request, response,
                new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "google"));
        return response;
    }

    private UriComponents succeed(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = respond(request, principal(user));

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).doesNotStartWith("/login");
        return UriComponentsBuilder.fromUriString(response.getRedirectedUrl()).build();
    }
}
