package com.example.host;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle login → refresh → rotation → réutilisation → révocation de la lignée (ADR-0001).
 */
@SpringBootTest(classes = HostApplication.class, properties = {
        "spring-boot-starter-auth.jwt.access-token-ttl=5m",
        "spring-boot-starter-auth.jwt.refresh-token-ttl=2d"
})
@AutoConfigureMockMvc
class RefreshTokenFlowTest {

    private static final String PASSWORD = "Correct-password1";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Value("${spring-boot-starter-auth.jwt.secret}")
    String secret;

    @BeforeEach
    void createUser() {
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM login_history");
        userRepository.deleteAll();
        AuthUser user = new AuthUser();
        user.setUsername("alice");
        user.setEmail("alice@example.com");
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setRoles(Set.of("ROLE_USER"));
        userRepository.save(user);
    }

    @Test
    void loginReturnsAccessTokenRefreshTokenAndLifetimes() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(blankOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(blankOrNullString())))
                .andExpect(jsonPath("$.expiresIn").value(300))
                .andExpect(jsonPath("$.refreshExpiresIn").value(172800));
    }

    @Test
    void accessTokenExpiresAccordingToAccessTokenTtl() throws Exception {
        String accessToken = JsonPath.read(login(), "$.token");

        Claims claims = Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(accessToken)
                .getPayload();

        assertThat(claims.getExpiration().getTime() - claims.getIssuedAt().getTime())
                .isEqualTo(Duration.ofMinutes(5).toMillis());
    }

    @Test
    void refreshRotatesAndRejectsTheOldRefreshToken() throws Exception {
        String first = JsonPath.read(login(), "$.refreshToken");

        String body = refresh(first)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(blankOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(blankOrNullString())))
                .andExpect(jsonPath("$.expiresIn").value(300))
                .andExpect(jsonPath("$.refreshExpiresIn").value(172800))
                .andExpect(jsonPath("$.username").value("alice"))
                .andReturn().getResponse().getContentAsString();
        String second = JsonPath.read(body, "$.refreshToken");

        assertThat(second).isNotEqualTo(first);
        refresh(first).andExpect(status().isUnauthorized());
    }

    @Test
    void reuseRevokesTheWholeLineage() throws Exception {
        String first = JsonPath.read(login(), "$.refreshToken");
        String second = JsonPath.read(refresh(first).andReturn().getResponse().getContentAsString(), "$.refreshToken");

        refresh(first).andExpect(status().isUnauthorized());

        refresh(second).andExpect(status().isUnauthorized());
    }

    @Test
    void twoLoginsOpenIndependentLineages() throws Exception {
        String lineageA = JsonPath.read(login(), "$.refreshToken");
        String lineageB = JsonPath.read(login(), "$.refreshToken");

        String lineageA2 = JsonPath.read(refresh(lineageA).andReturn().getResponse().getContentAsString(),
                "$.refreshToken");
        refresh(lineageA).andExpect(status().isUnauthorized());
        refresh(lineageA2).andExpect(status().isUnauthorized());

        refresh(lineageB).andExpect(status().isOk());
    }

    @Test
    void unknownRefreshTokenIsRejected() throws Exception {
        refresh("not-a-real-refresh-token").andExpect(status().isUnauthorized());
    }

    @Test
    void databaseNeverStoresTheClearValue() throws Exception {
        String first = JsonPath.read(login(), "$.refreshToken");
        String second = JsonPath.read(refresh(first).andReturn().getResponse().getContentAsString(), "$.refreshToken");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT * FROM refresh_tokens");
        assertThat(rows).isNotEmpty();
        for (Map<String, Object> row : rows) {
            for (Object column : row.values()) {
                String text = String.valueOf(column);
                assertThat(text).doesNotContain(first).doesNotContain(second);
            }
        }
        assertThat(rows).extracting(row -> row.get("TOKEN_HASH"))
                .contains(sha256(first), sha256(second));
    }

    private String login() throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}"));
    }

    private static String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
