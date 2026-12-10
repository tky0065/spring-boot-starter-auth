package com.example.claimsfailure;

import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.example.claimsfailure.FailingClaimsApplication.Mode;
import com.example.claimsfailure.FailingClaimsApplication.SwitchableCustomizer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Inscription avec un {@code JwtClaimsCustomizer} qui échoue, selon {@code registration.require-email-verification} :
 * <ul>
 *     <li>exigée (défaut) : l'inscription n'émet pas d'access token, le customizer n'est pas appelé, elle réussit ;</li>
 *     <li>non exigée : l'émission échoue, 500 générique sans détail interne, et le compte n'est pas créé.</li>
 * </ul>
 */
class RegistrationClaimsFailureTest {

    private static final String REGISTER_JSON = """
            {"username":"carol","email":"carol@example.com","password":"Carol-password1",
             "firstName":"Carol","lastName":"Doe"}""";

    abstract static class Base {

        @Autowired
        MockMvc mockMvc;

        @Autowired
        UserRepository userRepository;

        @Autowired
        JdbcTemplate jdbcTemplate;

        @Autowired
        SwitchableCustomizer customizer;

        @BeforeEach
        void clean() {
            customizer.setMode(Mode.OK);
            jdbcTemplate.update("DELETE FROM refresh_tokens");
            jdbcTemplate.update("DELETE FROM login_history");
            userRepository.deleteAll();
        }

        @AfterEach
        void reset() {
            customizer.setMode(Mode.OK);
        }

        ResultActions register() throws Exception {
            return mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                    .content(REGISTER_JSON));
        }
    }

    @Nested
    @SpringBootTest(classes = FailingClaimsApplication.class)
    @AutoConfigureMockMvc
    class EmailVerificationRequired extends Base {

        @ParameterizedTest
        @EnumSource(value = Mode.class, names = {"THROW", "OVERRIDE_RESERVED"})
        void failingCustomizerIsNotCalledAndRegistrationSucceeds(Mode mode) throws Exception {
            customizer.setMode(mode);

            register().andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value("carol"))
                    .andExpect(jsonPath("$.token").doesNotExist());

            assertThat(userRepository.findByUsername("carol")).isPresent();
        }
    }

    @Nested
    @SpringBootTest(classes = FailingClaimsApplication.class,
            properties = "spring-boot-starter-auth.registration.require-email-verification=false")
    @AutoConfigureMockMvc
    class EmailVerificationNotRequired extends Base {

        @ParameterizedTest
        @EnumSource(value = Mode.class, names = {"THROW", "OVERRIDE_RESERVED"})
        void failingCustomizerGivesAGeneric500AndCreatesNoAccount(Mode mode) throws Exception {
            customizer.setMode(mode);

            String body = register()
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.token").doesNotExist())
                    .andExpect(jsonPath("$.message").value("An error occurred during registration"))
                    .andReturn().getResponse().getContentAsString();

            assertThat(body)
                    .doesNotContain("SwitchableCustomizer")
                    .doesNotContain("claimsfailure")
                    .doesNotContain("secret failure detail")
                    .doesNotContain("reserved");
            assertThat(userRepository.count()).isZero();

            customizer.setMode(Mode.OK);
            register().andExpect(status().isOk())
                    .andExpect(jsonPath("$.token", not(blankOrNullString())));
        }

        @Test
        void workingCustomizerGivesAnAccessToken() throws Exception {
            register().andExpect(status().isOk())
                    .andExpect(jsonPath("$.token", not(blankOrNullString())));

            assertThat(userRepository.findByUsername("carol")).isPresent();
        }
    }
}
