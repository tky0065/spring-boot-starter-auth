package com.example.host;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.entities.RefreshToken;
import com.enokdev.spring_boot_starter_auth.repositories.RefreshTokenRepository;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle complet des refresh tokens dans une application hôte : login → refresh → rotation → réutilisation
 * → révocation de la lignée, expiration, et lignées indépendantes. TTL courts pour le test.
 */
@SpringBootTest(classes = HostApplication.class, properties = {
        "spring-boot-starter-auth.jwt.access-token-ttl=30s",
        "spring-boot-starter-auth.jwt.refresh-token-ttl=1h"
})
@AutoConfigureMockMvc
class RefreshTokenIntegrationTest {

    private static final String USERNAME = "bob";
    private static final String PASSWORD = "Correct-password1";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    RefreshTokenRepository refreshTokenRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Value("${spring-boot-starter-auth.jwt.secret}")
    String secret;

    @BeforeEach
    void createUser() {
        cleanUp();
        AuthUser user = new AuthUser();
        user.setUsername(USERNAME);
        user.setEmail("bob@example.com");
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setRoles(Set.of("ROLE_USER"));
        userRepository.save(user);
    }

    @AfterEach
    void cleanUp() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void loginOpensLineageAndReturnsTokenPairWithDurations() throws Exception {
        String body = login();

        assertThat(JsonPath.<String>read(body, "$.token")).isNotBlank();
        assertThat(JsonPath.<String>read(body, "$.refreshToken")).isNotBlank();
        assertThat(JsonPath.<Integer>read(body, "$.expiresIn")).isEqualTo(30);
        assertThat(JsonPath.<Integer>read(body, "$.refreshExpiresIn")).isEqualTo(3600);
    }

    @Test
    void accessTokenExpiresAccordingToAccessTokenTtl() throws Exception {
        String token = JsonPath.read(login(), "$.token");

        Claims claims = Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        assertThat(claims.getExpiration().getTime() - claims.getIssuedAt().getTime()).isEqualTo(30_000L);
    }

    @Test
    void refreshRotatesTokenAndRejectsTheOldOne() throws Exception {
        String first = loginRefreshToken();

        String body = refreshResponse(first).getResponse().getContentAsString();
        String second = JsonPath.read(body, "$.refreshToken");

        assertThat(JsonPath.<String>read(body, "$.token")).isNotBlank();
        assertThat(second).isNotEqualTo(first);
        assertThat(refreshStatus(first)).isEqualTo(401);
    }

    @Test
    void reusingAUsedTokenRevokesItsLineageButNotOtherLogins() throws Exception {
        String lineageFirst = loginRefreshToken();
        String lineageOther = loginRefreshToken();

        String lineageSecond = rotate(lineageFirst);

        // Réutilisation du token déjà utilisé : toute la lignée tombe, y compris le plus récent
        assertThat(refreshStatus(lineageFirst)).isEqualTo(401);
        assertThat(refreshStatus(lineageSecond)).isEqualTo(401);

        // L'autre login (lignée indépendante) reste valide
        assertThat(refreshStatus(lineageOther)).isEqualTo(200);
    }

    @Test
    void unknownRefreshTokenIsRejected() throws Exception {
        assertThat(refreshStatus("unknown-refresh-token")).isEqualTo(401);
    }

    @Test
    void expiredRefreshTokenIsRejected() throws Exception {
        String refreshToken = loginRefreshToken();

        RefreshToken stored = refreshTokenRepository.findAll().get(0);
        stored.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        refreshTokenRepository.save(stored);

        assertThat(refreshStatus(refreshToken)).isEqualTo(401);
    }

    @Test
    void refreshTokenIsStoredOnlyAsSha256Hash() throws Exception {
        String refreshToken = loginRefreshToken();

        List<RefreshToken> stored = refreshTokenRepository.findAll();
        String expectedHash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(refreshToken.getBytes(StandardCharsets.UTF_8)));

        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).getTokenHash()).isEqualTo(expectedHash).isNotEqualTo(refreshToken);
    }

    private String login() throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + USERNAME + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String loginRefreshToken() throws Exception {
        return JsonPath.read(login(), "$.refreshToken");
    }

    private MvcResult refreshResponse(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andReturn();
    }

    private int refreshStatus(String refreshToken) throws Exception {
        return refreshResponse(refreshToken).getResponse().getStatus();
    }

    private String rotate(String refreshToken) throws Exception {
        String body = refreshResponse(refreshToken).getResponse().getContentAsString();
        return JsonPath.read(body, "$.refreshToken");
    }
}
