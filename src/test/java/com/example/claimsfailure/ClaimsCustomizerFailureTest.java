package com.example.claimsfailure;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.example.claimsfailure.FailingClaimsApplication.Mode;
import com.example.claimsfailure.FailingClaimsApplication.SwitchableCustomizer;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Un customizer qui échoue fait échouer l'émission : 500 générique, aucun token, aucun détail interne dans la
 * réponse, et aucun effet de bord (ni lignée ouverte ni succès enregistré au login, refresh token non consommé).
 */
@SpringBootTest(classes = FailingClaimsApplication.class)
@AutoConfigureMockMvc
class ClaimsCustomizerFailureTest {

    private static final String PASSWORD = "Correct-password1";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    SwitchableCustomizer customizer;

    @BeforeEach
    void createUser() {
        customizer.setMode(Mode.OK);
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

    @AfterEach
    void reset() {
        customizer.setMode(Mode.OK);
    }

    @ParameterizedTest
    @EnumSource(value = Mode.class, names = {"THROW", "OVERRIDE_RESERVED"})
    void failingCustomizerOnLoginGivesAGeneric500WithoutSideEffects(Mode mode) throws Exception {
        customizer.setMode(mode);

        String body = login()
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertNoInternalDetail(body);
        assertThat(count("refresh_tokens")).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM login_history WHERE success = TRUE", Integer.class)).isZero();
    }

    @ParameterizedTest
    @EnumSource(value = Mode.class, names = {"THROW", "OVERRIDE_RESERVED"})
    void failingCustomizerOnRefreshGivesAGeneric500AndKeepsTheRefreshToken(Mode mode) throws Exception {
        String refreshToken = JsonPath.read(login().andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.refreshToken");
        customizer.setMode(mode);

        String body = refresh(refreshToken)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertNoInternalDetail(body);
        assertThat(count("refresh_tokens")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE used_at IS NULL AND revoked_at IS NULL",
                Integer.class)).isEqualTo(1);

        customizer.setMode(Mode.OK);
        refresh(refreshToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(blankOrNullString())));
    }

    private void assertNoInternalDetail(String body) {
        assertThat(body)
                .doesNotContain("SwitchableCustomizer")
                .doesNotContain("claimsfailure")
                .doesNotContain("secret failure detail")
                .doesNotContain("reserved");
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private ResultActions login() throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"alice\",\"password\":\"" + PASSWORD + "\"}"));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}"));
    }
}
