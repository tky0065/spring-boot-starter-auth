package com.example.host;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Le login renvoie un code HTTP qui reflète l'échec, sans token : 401 pour de mauvais identifiants (même corps
 * pour un utilisateur inconnu), 403 pour un compte inactif ou verrouillé (seulement si le mot de passe est
 * correct). Les échecs sont enregistrés dans l'historique et le verrouillage après échecs répétés fonctionne.
 */
@SpringBootTest(classes = HostApplication.class)
@AutoConfigureMockMvc
class LoginFailureStatusTest {

    private static final String PASSWORD = "Correct-password1";
    private static final String WRONG = "Wrong-password1";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void createUser() {
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM login_history");
        userRepository.deleteAll();
        AuthUser user = new AuthUser();
        user.setUsername("alice");
        user.setEmail("alice@example.com");
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setEmailVerified(true);
        user.setRoles(Set.of("ROLE_USER"));
        userRepository.save(user);
    }

    @Test
    void wrongPasswordGives401WithoutToken() throws Exception {
        login("alice", WRONG)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
    }

    @Test
    void unknownUserGivesTheSame401AsWrongPassword() throws Exception {
        String wrongPassword = login("alice", WRONG).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownUser = login("nobody", WRONG).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertThat(withoutTimestamp(unknownUser)).isEqualTo(withoutTimestamp(wrongPassword));
    }

    @Test
    void inactiveAccountGives403WithoutToken() throws Exception {
        update(user -> user.setEnabled(false));

        login("alice", PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
        assertThat(count("refresh_tokens")).isZero();
        assertThat(history(false)).isEqualTo(1);
    }

    @Test
    void lockedAccountGives403WithoutToken() throws Exception {
        lock();

        login("alice", PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
        assertThat(count("refresh_tokens")).isZero();
        assertThat(history(false)).isEqualTo(1);
    }

    @Test
    void inactiveOrLockedAccountWithWrongPasswordLooksLikeBadCredentials() throws Exception {
        String reference = withoutTimestamp(login("nobody", WRONG).andReturn().getResponse().getContentAsString());

        update(user -> user.setEnabled(false));
        assertThat(withoutTimestamp(login("alice", WRONG).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString())).isEqualTo(reference);

        update(user -> user.setEnabled(true));
        lock();
        assertThat(withoutTimestamp(login("alice", WRONG).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString())).isEqualTo(reference);
    }

    @Test
    void failedAttemptIsRecordedInLoginHistory() throws Exception {
        login("alice", WRONG).andExpect(status().isUnauthorized());

        assertThat(history(false)).isEqualTo(1);
        assertThat(history(true)).isZero();
    }

    @Test
    void failureReasonIsRecordedAndDeletingAUserRemovesItsHistory() throws Exception {
        login("alice", WRONG).andExpect(status().isUnauthorized());
        login("alice", PASSWORD).andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT failure_reason FROM login_history WHERE success = false", String.class))
                .isEqualTo("BAD_CREDENTIALS");

        userRepository.delete(userRepository.findByUsername("alice").orElseThrow());

        assertThat(count("login_history")).isZero();
        assertThat(count("refresh_tokens")).isZero();
    }

    @Test
    void repeatedFailuresLockTheAccount() throws Exception {
        for (int i = 0; i < 3; i++) {
            login("alice", WRONG).andExpect(status().isUnauthorized());
        }

        assertThat(userRepository.findByUsername("alice").orElseThrow().isAccountNonLocked()).isFalse();
        login("alice", PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.token").doesNotExist());
    }

    @Test
    void expiredLockIsLiftedAndSuccessfulLoginIsUnchanged() throws Exception {
        update(user -> {
            user.setAccountNonLocked(false);
            user.setLockTime(LocalDateTime.now().minusHours(25));
        });

        login("alice", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(blankOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(blankOrNullString())))
                .andExpect(jsonPath("$.type").value("Bearer"));
        assertThat(history(true)).isEqualTo(1);
    }

    private void lock() {
        update(user -> {
            user.setAccountNonLocked(false);
            user.setLockTime(LocalDateTime.now());
        });
    }

    /** {@code AuthUser.prePersist} initialise le verrouillage à l'insertion : l'état du compte est modifié après coup. */
    private void update(java.util.function.Consumer<AuthUser> change) {
        AuthUser user = userRepository.findByUsername("alice").orElseThrow();
        change.accept(user);
        userRepository.save(user);
    }

    private int history(boolean success) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM login_history WHERE success = ?",
                Integer.class, success);
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private static String withoutTimestamp(String body) {
        return body.replaceAll("\"timestamp\":\"[^\"]*\"", "");
    }

    private ResultActions login(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
    }
}
