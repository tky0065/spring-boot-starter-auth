package com.example.claims;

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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Les {@code JwtClaimsCustomizer} de l'hôte enrichissent l'access token du login et du refresh, dans l'ordre
 * {@code @Order}.
 */
@SpringBootTest(classes = ClaimsApplication.class)
@AutoConfigureMockMvc
class JwtClaimsCustomizerTest {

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
    void customClaimIsInTheLoginAccessToken() throws Exception {
        Claims claims = decode(JsonPath.read(login(), "$.token"));

        assertThat(claims.get("tenant", String.class)).isEqualTo("acme-alice");
        assertThat(claims.getSubject()).isEqualTo("alice");
        assertThat(claims.get("roles", List.class)).containsExactly("ROLE_USER");
    }

    @Test
    void customClaimIsInTheRefreshedAccessToken() throws Exception {
        String refreshToken = JsonPath.read(login(), "$.refreshToken");

        String body = mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Claims claims = decode(JsonPath.read(body, "$.token"));

        assertThat(claims.get("tenant", String.class)).isEqualTo("acme-alice");
        assertThat(claims.get("trail", List.class)).containsExactly("first", "second");
    }

    @Test
    void customizersApplyInOrderAnnotationOrder() throws Exception {
        Claims claims = decode(JsonPath.read(login(), "$.token"));

        assertThat(claims.get("trail", List.class)).containsExactly("first", "second");
    }

    @Test
    void customizedAccessTokenStillAuthenticates() throws Exception {
        String accessToken = JsonPath.read(login(), "$.token");

        assertThat(decode(accessToken).get("serviceAware", Boolean.class)).isTrue();
        mockMvc.perform(get("/api/auth/current-user").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/current-user"))
                .andExpect(status().isUnauthorized());
    }

    private String login() throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private Claims decode(String accessToken) {
        return Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(accessToken)
                .getPayload();
    }
}
