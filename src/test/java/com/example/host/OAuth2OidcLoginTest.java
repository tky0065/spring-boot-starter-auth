package com.example.host;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.oauth2.AuthProvider;
import com.enokdev.spring_boot_starter_auth.oauth2.CustomOidcUserService;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationFailureHandler;
import com.enokdev.spring_boot_starter_auth.oauth2.OAuth2AuthenticationSuccessHandler;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.oidc.authentication.OidcAuthorizationCodeAuthenticationProvider;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Google avec la registration par défaut de Spring Boot (scopes {@code openid}, {@code profile}, {@code email}) :
 * la connexion passe par OpenID Connect et suit les mêmes règles que le chemin OAuth2 (issue #18).
 */
@SpringBootTest(classes = HostApplication.class, properties = {
        "spring-boot-starter-auth.oauth2.enabled=true",
        "spring-boot-starter-auth.oauth2.success-url=http://localhost:3000/oauth2/redirect",
        "spring-boot-starter-auth.oauth2.failure-url=/login?error=oauth2-failed",
        "spring.security.oauth2.client.registration.google.client-id=google-client",
        "spring.security.oauth2.client.registration.google.client-secret=google-secret",
        "spring.security.oauth2.client.registration.google.redirect-uri={baseUrl}/oauth2/callback/{registrationId}",
        "spring.security.oauth2.client.registration.github.client-id=github-client",
        "spring.security.oauth2.client.registration.github.client-secret=github-secret",
        "spring.security.oauth2.client.registration.github.redirect-uri={baseUrl}/oauth2/callback/{registrationId}"
})
@AutoConfigureMockMvc
class OAuth2OidcLoginTest {

    private static final String GOOGLE_USERINFO = "https://www.googleapis.com/oauth2/v3/userinfo";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    OAuth2AuthenticationSuccessHandler successHandler;

    @Autowired
    OAuth2AuthenticationFailureHandler failureHandler;

    @Autowired
    UserRepository userRepository;

    @Autowired
    ClientRegistrationRepository clientRegistrations;

    @Autowired
    IAuthService authService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    FilterChainProxy filterChainProxy;

    @Autowired
    CustomOidcUserService oidcUserService;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        userRepository.deleteAll();
    }

    @Test
    void defaultGoogleRegistrationRequestsOpenid() throws Exception {
        assertThat(clientRegistrations.findByRegistrationId("google").getScopes()).contains("openid");

        mockMvc.perform(get("/oauth2/authorize/google"))
                .andExpect(status().is3xxRedirection())
                .andExpect(MockMvcResultMatchers.header().string("Location", containsString("openid")));
    }

    @Test
    // Test de câblage volontairement « smoke » : il lit des internes de Spring Security par
    // réflexion (seule preuve que .oidcUserService(...) est branché). À adapter si une montée
    // de version de Spring Security renomme ces champs.
    void loginFilterUsesTheStarterOidcUserService() {
        OAuth2LoginAuthenticationFilter filter = filterChainProxy.getFilterChains().stream()
                .flatMap(chain -> chain.getFilters().stream())
                .filter(OAuth2LoginAuthenticationFilter.class::isInstance)
                .map(OAuth2LoginAuthenticationFilter.class::cast)
                .findFirst().orElseThrow();
        AuthenticationManager manager = (AuthenticationManager) ReflectionTestUtils.invokeMethod(filter,
                "getAuthenticationManager");
        List<AuthenticationProvider> providers = ((ProviderManager) manager).getProviders();
        OidcAuthorizationCodeAuthenticationProvider oidc = providers.stream()
                .filter(OidcAuthorizationCodeAuthenticationProvider.class::isInstance)
                .map(OidcAuthorizationCodeAuthenticationProvider.class::cast)
                .findFirst().orElseThrow();

        assertThat(ReflectionTestUtils.getField(oidc, "userService")).isSameAs(oidcUserService);
    }

    @Test
    void newGoogleUserGetsAPairUsableOnProtectedEndpointsAndRefresh() throws Exception {
        Map<String, String> params = redirectParams(callback(true, "Dora D."));

        AuthUser dora = userRepository.findByEmail("dora@example.com").orElseThrow();
        assertThat(dora.getProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(dora.getProviderId()).isEqualTo("google-sub-1");
        assertThat(dora.getUsername()).isEqualTo("dora@example.com");
        assertThat(dora.isEmailVerified()).isTrue();
        assertThat(dora.getImageUrl()).isEqualTo("https://example.com/dora.png");
        assertThat(lineages()).isEqualTo(1);

        mockMvc.perform(get("/api/auth/current-user").header("Authorization", "Bearer " + params.get("token")))
                .andExpect(status().isOk());
        String body = mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + params.get("refreshToken") + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("dora@example.com"))
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(get("/api/auth/current-user")
                        .header("Authorization", "Bearer " + JsonPath.read(body, "$.token")))
                .andExpect(status().isOk());
    }

    @Test
    void returningGoogleUserKeepsItsAccountAndGetsANewLineage() throws Exception {
        redirectParams(callback(true, "Dora"));
        redirectParams(callback(true, "Dora D."));

        assertThat(userRepository.count()).isEqualTo(1);
        assertThat(userRepository.findByEmail("dora@example.com").orElseThrow().getName()).isEqualTo("Dora D.");
        assertThat(lineages()).isEqualTo(2);
    }

    @Test
    void unverifiedGoogleEmailIsRefused() throws Exception {
        assertRefused(callback(false, "Dora"));

        assertThat(userRepository.count()).isZero();
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void disabledUserIsRefused() throws Exception {
        AuthUser dora = existingGoogleUser();
        dora.setEnabled(false);
        userRepository.save(dora);

        assertRefused(callback(true, "Dora"));
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void lockedUserIsRefusedAndAnExpiredLockIsLifted() throws Exception {
        AuthUser dora = existingGoogleUser();
        dora.setAccountNonLocked(false);
        dora.setLockTime(LocalDateTime.now().minusHours(1));
        userRepository.save(dora);

        assertRefused(callback(true, "Dora"));
        assertThat(refreshTokenCount()).isZero();

        dora = userRepository.findByEmail("dora@example.com").orElseThrow();
        dora.setLockTime(LocalDateTime.now().minusHours(25));
        userRepository.save(dora);

        assertThat(redirectParams(callback(true, "Dora")).get("refreshToken")).isNotBlank();
        assertThat(userRepository.findByEmail("dora@example.com").orElseThrow().isAccountNonLocked()).isTrue();
    }

    @Test
    void emailAlreadyUsedAsAnotherUsernameIsRefusedWithoutLinkingAccounts() throws Exception {
        AuthUser local = new AuthUser();
        local.setUsername("dora@example.com");
        local.setEmail("someone-else@example.com");
        local.setPassword("x");
        userRepository.save(local);

        assertRefused(callback(true, "Dora"));

        assertThat(userRepository.findByEmail("dora@example.com")).isEmpty();
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void emailRegisteredWithAnotherProviderIsRefused() throws Exception {
        AuthUser dora = existingGoogleUser();
        dora.setProvider(AuthProvider.GITHUB);
        userRepository.save(dora);

        assertRefused(callback(true, "Dora"));
        assertThat(refreshTokenCount()).isZero();
    }

    @Test
    void principalIsAnOidcUserCarryingTheIdToken() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer provider = userInfo(restTemplate, true, "Dora");
        CustomOidcUserService service = new CustomOidcUserService(userRepository, authService);
        service.setOauth2UserService(userInfoService(restTemplate));

        OidcUser principal = service.loadUser(request(true));

        provider.verify();
        assertThat(principal.getIdToken().getSubject()).isEqualTo("google-sub-1");
        assertThat(principal.getEmail()).isEqualTo("dora@example.com");
        assertThat(principal.getAuthorities()).extracting(Object::toString)
                .contains("ROLE_USER")
                .doesNotContain("ROLE_ROLE_USER");
    }

    private AuthUser existingGoogleUser() {
        AuthUser user = new AuthUser();
        user.setUsername("dora@example.com");
        user.setEmail("dora@example.com");
        user.setName("Dora");
        user.setProvider(AuthProvider.GOOGLE);
        user.setProviderId("google-sub-1");
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setRoles(Set.of("ROLE_USER"));
        return userRepository.save(user);
    }

    /**
     * Rejoue la fin du flux OIDC sans réseau : id token simulé, userinfo Google simulé, service OIDC du starter,
     * puis gestionnaire de succès (ou d'échec), comme le filtre de login.
     */
    private MockHttpServletResponse callback(boolean emailVerified, String name) throws Exception {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer provider = userInfo(restTemplate, emailVerified, name);
        CustomOidcUserService service = new CustomOidcUserService(userRepository, authService);
        service.setOauth2UserService(userInfoService(restTemplate));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/callback/google");
        MockHttpServletResponse response = new MockHttpServletResponse();
        OidcUser principal;
        try {
            principal = service.loadUser(request(emailVerified));
        } catch (AuthenticationException e) {
            failureHandler.onAuthenticationFailure(request, response, e);
            return response;
        } finally {
            provider.verify();
        }
        successHandler.onAuthenticationSuccess(request, response,
                new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "google"));
        return response;
    }

    private OidcUserRequest request(boolean emailVerified) {
        ClientRegistration registration = clientRegistrations.findByRegistrationId("google");
        Instant now = Instant.now();
        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                "provider-access-token", now, now.plusSeconds(60), Set.of("openid", "profile", "email"));
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", "https://accounts.google.com");
        claims.put("sub", "google-sub-1");
        claims.put("aud", List.of("google-client"));
        claims.put("email", "dora@example.com");
        claims.put("email_verified", emailVerified);
        OidcIdToken idToken = new OidcIdToken("id-token", now, now.plusSeconds(60), claims);
        return new OidcUserRequest(registration, accessToken, idToken);
    }

    private static MockRestServiceServer userInfo(RestTemplate restTemplate, boolean emailVerified, String name) {
        restTemplate.setErrorHandler(new OAuth2ErrorResponseErrorHandler());
        MockRestServiceServer provider = MockRestServiceServer.bindTo(restTemplate).build();
        provider.expect(requestTo(GOOGLE_USERINFO))
                .andExpect(header("Authorization", "Bearer provider-access-token"))
                .andRespond(withSuccess("""
                        {"sub": "google-sub-1", "name": "%s", "email": "dora@example.com",
                         "email_verified": %s, "picture": "https://example.com/dora.png"}"""
                        .formatted(name, emailVerified), MediaType.APPLICATION_JSON));
        return provider;
    }

    private static DefaultOAuth2UserService userInfoService(RestTemplate restTemplate) {
        DefaultOAuth2UserService userInfoService = new DefaultOAuth2UserService();
        userInfoService.setRestOperations(restTemplate);
        return userInfoService;
    }

    private static Map<String, String> redirectParams(MockHttpServletResponse response) {
        assertThat(response.getRedirectedUrl()).startsWith("http://localhost:3000/oauth2/redirect?");
        Map<String, String> params = UriComponentsBuilder.fromUriString(response.getRedirectedUrl()).build()
                .getQueryParams().toSingleValueMap();
        assertThat(params.get("token")).isNotBlank();
        assertThat(params.get("refreshToken")).isNotBlank();
        return params;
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

    private int lineages() {
        return jdbcTemplate.queryForObject("SELECT COUNT(DISTINCT lineage_id) FROM refresh_tokens", Integer.class);
    }
}
