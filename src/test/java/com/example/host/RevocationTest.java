package com.example.host;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Révocations (ADR-0001) : logout de la lignée courante, reset de mot de passe, utilisateur désactivé ou verrouillé.
 */
@SpringBootTest(classes = HostApplication.class)
@AutoConfigureMockMvc
class RevocationTest {

    private static final String PASSWORD = "Correct-password1";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void createUsers() {
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM login_history");
        userRepository.deleteAll();
        createUser("alice");
        createUser("bob");
    }

    @Test
    void logoutRevokesOnlyTheCurrentLineage() throws Exception {
        Session a = login("alice");
        Session b = login("alice");

        logout(a.accessToken(), a.refreshToken()).andExpect(status().isOk());

        refresh(a.refreshToken()).andExpect(status().isUnauthorized());
        refresh(b.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void logoutWithTheLatestRefreshTokenRevokesTheLineageAfterRotation() throws Exception {
        Session a = login("alice");
        String rotated = JsonPath.read(refresh(a.refreshToken()).andReturn().getResponse().getContentAsString(),
                "$.refreshToken");

        logout(a.accessToken(), rotated).andExpect(status().isOk());

        refresh(rotated).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutCannotRevokeAnotherUsersLineage() throws Exception {
        Session alice = login("alice");
        Session bob = login("bob");

        logout(alice.accessToken(), bob.refreshToken()).andExpect(status().isOk());

        refresh(bob.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void logoutWithUnknownRefreshTokenIsANoOp() throws Exception {
        Session a = login("alice");

        logout(a.accessToken(), "not-a-real-refresh-token").andExpect(status().isOk());

        refresh(a.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void logoutWithoutRefreshTokenIsABadRequest() throws Exception {
        Session a = login("alice");

        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + a.accessToken()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + a.accessToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        refresh(a.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void logoutWithoutAccessTokenIsUnauthorizedAndRevokesNothing() throws Exception {
        Session a = login("alice");

        mockMvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content(body(a.refreshToken())))
                .andExpect(status().isUnauthorized());

        refresh(a.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void accessTokenStillWorksAfterLogoutUntilItExpires() throws Exception {
        Session a = login("alice");

        logout(a.accessToken(), a.refreshToken()).andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/current-user").header("Authorization", "Bearer " + a.accessToken()))
                .andExpect(status().isOk());
    }

    @Test
    void passwordResetRevokesAllLineagesOfTheUser() throws Exception {
        Session a = login("alice");
        Session b = login("alice");
        Session bob = login("bob");
        AuthUser alice = userRepository.findByUsername("alice").orElseThrow();
        alice.setResetToken("reset-token-alice");
        alice.setResetTokenExpiry(LocalDateTime.now().plusHours(1));
        userRepository.save(alice);

        mockMvc.perform(post("/api/auth/reset-password")
                        .param("token", "reset-token-alice")
                        .param("newPassword", "New-password2"))
                .andExpect(status().isOk());

        refresh(a.refreshToken()).andExpect(status().isUnauthorized());
        refresh(b.refreshToken()).andExpect(status().isUnauthorized());
        refresh(bob.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void disabledUserCannotRefresh() throws Exception {
        Session a = login("alice");
        updateUser("alice", user -> user.setEnabled(false));

        refresh(a.refreshToken()).andExpect(status().isUnauthorized());

        // Le refresh token n'est ni consommé ni révoqué : réactivé, le compte retrouve sa session.
        updateUser("alice", user -> user.setEnabled(true));
        refresh(a.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void lockedUserCannotRefresh() throws Exception {
        Session a = login("alice");
        updateUser("alice", user -> {
            user.setAccountNonLocked(false);
            user.setLockTime(LocalDateTime.now());
        });

        refresh(a.refreshToken()).andExpect(status().isUnauthorized());

        // Refus sans consommation : déverrouillé, le compte retrouve sa session.
        updateUser("alice", user -> {
            user.setAccountNonLocked(true);
            user.setLockTime(null);
        });
        refresh(a.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void invalidOrExpiredResetTokenRevokesNothing() throws Exception {
        Session a = login("alice");
        AuthUser alice = userRepository.findByUsername("alice").orElseThrow();
        alice.setResetToken("expired-reset-token");
        alice.setResetTokenExpiry(LocalDateTime.now().minusMinutes(1));
        userRepository.save(alice);

        mockMvc.perform(post("/api/auth/reset-password")
                .param("token", "unknown-reset-token")
                .param("newPassword", "New-password2"));
        mockMvc.perform(post("/api/auth/reset-password")
                .param("token", "expired-reset-token")
                .param("newPassword", "New-password2"));

        refresh(a.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void logoutWithAnAlreadyRotatedRefreshTokenStillRevokesItsLineage() throws Exception {
        Session a = login("alice");
        String rotated = com.jayway.jsonpath.JsonPath.read(
                refresh(a.refreshToken()).andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString(), "$.refreshToken");

        logout(a.accessToken(), a.refreshToken()).andExpect(status().isOk());

        refresh(rotated).andExpect(status().isUnauthorized());
    }

    @Test
    void userWhoseLockHasExpiredCanRefresh() throws Exception {
        Session a = login("alice");
        updateUser("alice", user -> {
            user.setAccountNonLocked(false);
            user.setLockTime(LocalDateTime.now().minusHours(25));
        });

        refresh(a.refreshToken()).andExpect(status().isOk());
        AuthUser unlocked = userRepository.findByUsername("alice").orElseThrow();
        org.assertj.core.api.Assertions.assertThat(unlocked.isAccountNonLocked()).isTrue();
        org.assertj.core.api.Assertions.assertThat(unlocked.getLockTime()).isNull();
    }

    private void createUser(String username) {
        AuthUser user = new AuthUser();
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setRoles(Set.of("ROLE_USER"));
        userRepository.save(user);
    }

    private void updateUser(String username, java.util.function.Consumer<AuthUser> change) {
        AuthUser user = userRepository.findByUsername(username).orElseThrow();
        change.accept(user);
        userRepository.save(user);
    }

    private Session login(String username) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new Session(JsonPath.read(body, "$.token"), JsonPath.read(body, "$.refreshToken"));
    }

    private ResultActions logout(String accessToken, String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/auth/logout")
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(refreshToken)));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(body(refreshToken)));
    }

    private static String body(String refreshToken) {
        return "{\"refreshToken\":\"" + refreshToken + "\"}";
    }

    private record Session(String accessToken, String refreshToken) {
    }
}
