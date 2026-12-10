package com.example.host;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.oauth2.AuthProvider;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.enokdev.spring_boot_starter_auth.services.RefreshTokenService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Confirmation d'e-mail ({@code registration.require-email-verification}) : exigée par défaut pour les comptes
 * locaux, au login comme au refresh ; désactivable par l'hôte.
 */
class EmailVerificationTest {

    private static final String PASSWORD = "Carol-password1";
    private static final String WRONG = "Wrong-password1";
    private static final String REGISTER_JSON = """
            {"username":"carol","email":"carol@example.com","password":"%s","firstName":"Carol","lastName":"Doe"}"""
            .formatted(PASSWORD);

    abstract static class Base {

        @Autowired
        MockMvc mockMvc;

        @Autowired
        UserRepository userRepository;

        @Autowired
        JdbcTemplate jdbcTemplate;

        @Autowired
        RefreshTokenService refreshTokenService;

        @BeforeEach
        void clean() {
            jdbcTemplate.update("DELETE FROM refresh_tokens");
            jdbcTemplate.update("DELETE FROM login_history");
            userRepository.deleteAll();
        }

        ResultActions register() throws Exception {
            return mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                    .content(REGISTER_JSON));
        }

        ResultActions login(String password) throws Exception {
            return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"carol\",\"password\":\"" + password + "\"}"));
        }

        ResultActions refresh(String refreshToken) throws Exception {
            return mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"refreshToken\":\"" + refreshToken + "\"}"));
        }

        void confirm() throws Exception {
            String token = carol().getEmailConfirmationToken();
            assertThat(token).isNotBlank();
            mockMvc.perform(get("/api/auth/confirm-email").param("token", token)).andExpect(status().isOk());
        }

        AuthUser carol() {
            return userRepository.findByUsername("carol").orElseThrow();
        }

        void update(java.util.function.Consumer<AuthUser> change) {
            AuthUser user = carol();
            change.accept(user);
            userRepository.save(user);
        }

        String failureReason() {
            return jdbcTemplate.queryForObject(
                    "SELECT failure_reason FROM login_history WHERE success = false", String.class);
        }
    }

    @Nested
    @SpringBootTest(classes = HostApplication.class)
    @AutoConfigureMockMvc
    class RequiredByDefault extends Base {

        @Test
        void registrationCreatesAnActiveUnverifiedAccountWithoutAccessToken() throws Exception {
            register().andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value("carol"))
                    .andExpect(jsonPath("$.token").doesNotExist());

            AuthUser carol = carol();
            assertThat(carol.isEnabled()).as("enabled is the admin switch, true at registration").isTrue();
            assertThat(carol.isEmailVerified()).isFalse();
            assertThat(carol.getProvider()).isEqualTo(AuthProvider.LOCAL);
        }

        @Test
        void unverifiedAccountWithTheRightPasswordGets403AndDoesNotCountTowardLockout() throws Exception {
            register();

            for (int i = 0; i < 3; i++) {
                login(PASSWORD)
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.message").value("Email not verified. Please check your email."))
                        .andExpect(jsonPath("$.token").doesNotExist())
                        .andExpect(jsonPath("$.refreshToken").doesNotExist());
            }

            assertThat(carol().isAccountNonLocked()).isTrue();
            assertThat(carol().getFailedAttempts()).isZero();
        }

        @Test
        void unverifiedAccountIsRecordedWithItsReasonAndStaysUnlocked() throws Exception {
            register();
            login(PASSWORD).andExpect(status().isForbidden());

            assertThat(failureReason()).isEqualTo("EMAIL_NOT_VERIFIED");
            assertThat(carol().getFailedAttempts()).isZero();
            assertThat(carol().isAccountNonLocked()).isTrue();
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Integer.class)).isZero();
        }

        @Test
        void unverifiedAccountWithAWrongPasswordLooksLikeBadCredentials() throws Exception {
            register();

            login(WRONG)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid username or password"));
            assertThat(failureReason()).isEqualTo("BAD_CREDENTIALS");
        }

        @Test
        void confirmationLetsTheUserLogIn() throws Exception {
            register();
            login(PASSWORD).andExpect(status().isForbidden());

            confirm();

            AuthUser carol = carol();
            assertThat(carol.isEmailVerified()).isTrue();
            assertThat(carol.getEmailConfirmationToken()).isNull();
            login(PASSWORD)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token", not(blankOrNullString())))
                    .andExpect(jsonPath("$.refreshToken", not(blankOrNullString())));
        }

        @Test
        void confirmationDoesNotReEnableADisabledAccount() throws Exception {
            register();
            update(user -> user.setEnabled(false));

            confirm();

            assertThat(carol().isEnabled()).isFalse();
            login(PASSWORD)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Account is not activated. Please check your email."));
        }

        @Test
        void refreshIsRefusedForAnUnverifiedLocalAccount() throws Exception {
            register();
            confirm();
            String refreshToken = JsonPath.read(login(PASSWORD).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(), "$.refreshToken");

            update(user -> user.setEmailVerified(false));
            refresh(refreshToken).andExpect(status().isUnauthorized());

            update(user -> user.setEmailVerified(true));
            refresh(refreshToken).andExpect(status().isOk());
        }

        @Test
        void githubAccountWithoutProviderVerifiedEmailIsNotLockedOut() throws Exception {
            AuthUser github = new AuthUser();
            github.setUsername("gina@example.com");
            github.setEmail("gina@example.com");
            github.setProvider(AuthProvider.GITHUB);
            github.setProviderId("42");
            github.setEnabled(true);
            github.setEmailVerified(false);
            github = userRepository.save(github);
            assertThat(github.isEmailVerified()).isFalse();

            String refreshToken = refreshTokenService.open(github).value();

            refresh(refreshToken).andExpect(status().isOk());
        }

        @Test
        void hostCanCreateAVerifiedLocalAccount() {
            AuthUser user = new AuthUser();
            user.setUsername("dave");
            user.setEmail("dave@example.com");
            user.setEmailVerified(true);
            user.setEnabled(false);

            AuthUser saved = userRepository.save(user);

            assertThat(saved.isEmailVerified()).as("prePersist keeps the caller's emailVerified").isTrue();
            assertThat(saved.isEnabled()).as("prePersist keeps the caller's enabled").isFalse();
        }
    }

    @Nested
    @SpringBootTest(classes = HostApplication.class,
            properties = "spring-boot-starter-auth.registration.require-email-verification=false")
    @AutoConfigureMockMvc
    class NotRequired extends Base {

        @Test
        void registeredAccountIsUsableImmediately() throws Exception {
            register().andExpect(status().isOk())
                    .andExpect(jsonPath("$.token", not(blankOrNullString())));

            String refreshToken = JsonPath.read(login(PASSWORD)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token", not(blankOrNullString())))
                    .andReturn().getResponse().getContentAsString(), "$.refreshToken");
            refresh(refreshToken).andExpect(status().isOk());
            assertThat(carol().isEmailVerified()).isFalse();
        }
    }
}
