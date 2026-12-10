package com.example.host;

import com.enokdev.spring_boot_starter_auth.config.OAuth2Properties;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.oauth2.AuthProvider;
import com.enokdev.spring_boot_starter_auth.oauth2.CustomOAuth2UserService;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationSuccessHandler;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2UserPrincipal;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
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
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    JdbcTemplate jdbcTemplate;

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
        oauthUser.setRoles(Set.of("USER"));
        user = userRepository.save(oauthUser);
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
    void unauthorizedRedirectUriIsRejectedWithoutIssuingTokens() {
        for (String uri : new String[]{
                "https://evil.example.com/steal",
                "http://localhost:3000.evil.com/oauth2/redirect",
                "http://localhost:3000@evil.com/oauth2/redirect",
                "https://app.example.com/callbackevil"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/callback/google");
            request.setParameter("redirect_uri", uri);

            assertThatThrownBy(() -> succeed(request))
                    .as(uri)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Integer.class)).isZero();
    }

    @Test
    void withoutAuthorizedRedirectUrisNoRequestedRedirectIsAccepted() {
        OAuth2Properties properties = new OAuth2Properties();
        OAuth2AuthenticationSuccessHandler handler = new OAuth2AuthenticationSuccessHandler(null, null, properties);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/callback/google");
        request.setParameter("redirect_uri", "http://localhost:3000/oauth2/redirect");

        assertThatThrownBy(() -> handler.onAuthenticationSuccess(request, new MockHttpServletResponse(),
                new OAuth2AuthenticationToken(OAuth2UserPrincipal.create(user, Map.of("sub", "x")), Set.of(), "google")))
                .isInstanceOf(IllegalArgumentException.class);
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
        // id au-delà d'un int : désérialisé en Long
        Map<String, String> params = loginThroughProvider("github", "https://api.github.com/user", """
                {"id": 5000000000, "login": "erin-gh", "name": "Erin", "email": "erin@example.com",
                 "avatar_url": "https://avatars.example.com/erin"}""");

        AuthUser erin = userRepository.findByEmail("erin@example.com").orElseThrow();
        assertThat(erin.getProvider()).isEqualTo(AuthProvider.GITHUB);
        assertThat(erin.getProviderId()).isEqualTo("5000000000");
        assertThat(erin.getUsername()).isNotBlank();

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
        String userInfo = """
                {"sub": "google-sub-1", "name": "Dora D.", "email": "dora@example.com",
                 "picture": "https://example.com/dora.png"}""";
        loginThroughProvider("google", "https://www.googleapis.com/oauth2/v3/userinfo", userInfo);
        Map<String, String> params =
                loginThroughProvider("google", "https://www.googleapis.com/oauth2/v3/userinfo", userInfo);

        assertThat(userRepository.count()).isEqualTo(1);
        assertThat(userRepository.findByEmail("dora@example.com").orElseThrow().getName()).isEqualTo("Dora D.");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT lineage_id) FROM refresh_tokens", Integer.class)).isEqualTo(2);
        mockMvc.perform(get("/api/auth/current-user").header("Authorization", "Bearer " + params.get("token")))
                .andExpect(status().isOk());
    }

    /**
     * Rejoue la fin du flux OAuth2 sans réseau : le service utilisateur du starter interroge le userinfo
     * simulé du fournisseur, puis le gestionnaire de succès émet la paire.
     */
    private Map<String, String> loginThroughProvider(String registrationId, String userInfoUri, String userInfoJson)
            throws Exception {
        RestTemplate restTemplate = new RestTemplate();
        restTemplate.setErrorHandler(new OAuth2ErrorResponseErrorHandler());
        MockRestServiceServer provider = MockRestServiceServer.bindTo(restTemplate).build();
        provider.expect(requestTo(userInfoUri))
                .andExpect(header("Authorization", "Bearer provider-access-token"))
                .andRespond(withSuccess(userInfoJson, MediaType.APPLICATION_JSON));
        CustomOAuth2UserService userService = new CustomOAuth2UserService(userRepository);
        userService.setRestOperations(restTemplate);

        ClientRegistration registration = clientRegistrations.findByRegistrationId(registrationId);
        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                "provider-access-token", Instant.now(), Instant.now().plusSeconds(60));
        OAuth2User principal = userService.loadUser(new OAuth2UserRequest(registration, accessToken));
        provider.verify();

        OAuth2AuthenticationToken authentication =
                new OAuth2AuthenticationToken(principal, principal.getAuthorities(), registrationId);
        MockHttpServletResponse response = new MockHttpServletResponse();
        successHandler.onAuthenticationSuccess(
                new MockHttpServletRequest("GET", "/oauth2/callback/" + registrationId), response, authentication);
        return UriComponentsBuilder.fromUriString(response.getRedirectedUrl()).build()
                .getQueryParams().toSingleValueMap();
    }

    private UriComponents succeed(MockHttpServletRequest request) throws Exception {
        OAuth2UserPrincipal principal = OAuth2UserPrincipal.create(user,
                Map.of("sub", "google-sub-1", "email", "dora@example.com", "name", "Dora"));
        OAuth2AuthenticationToken authentication =
                new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "google");
        MockHttpServletResponse response = new MockHttpServletResponse();

        successHandler.onAuthenticationSuccess(request, response, authentication);

        assertThat(response.getStatus()).isEqualTo(302);
        return UriComponentsBuilder.fromUriString(response.getRedirectedUrl()).build();
    }
}
