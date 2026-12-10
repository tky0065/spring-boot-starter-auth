package com.example.host;

import com.enokdev.spring_boot_starter_auth.api.IEmailService;
import com.enokdev.spring_boot_starter_auth.exeption.EmailSendException;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Inscription quand la confirmation d'e-mail n'est pas exigée : l'e-mail de confirmation est facultatif, son échec
 * ne bloque donc pas l'inscription. Et un doublon qui passe la vérification préalable (inscriptions concurrentes)
 * reste un 400, pas un 500.
 */
@SpringBootTest(classes = HostApplication.class,
        properties = "spring-boot-starter-auth.registration.require-email-verification=false")
@AutoConfigureMockMvc
class RegistrationWithoutVerificationTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoSpyBean
    UserRepository userRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoBean
    IEmailService emailService;

    @BeforeEach
    void clean() {
        reset(emailService, userRepository);
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM login_history");
        userRepository.deleteAll();
    }

    @Test
    void confirmationEmailFailureDoesNotBlockRegistrationWhenVerificationIsNotRequired() throws Exception {
        doThrow(new EmailSendException("smtp down", new RuntimeException()))
                .when(emailService).sendConfirmationEmail(anyString(), anyString());

        register("carol", "carol@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void duplicateThatSlipsPastThePreCheckStillGives400() throws Exception {
        register("carol", "carol@example.com").andExpect(status().isOk());
        // Simule une inscription concurrente : la vérification préalable ne voit pas encore l'autre compte.
        doReturn(false).when(userRepository).existsByUsername("carol");

        register("carol", "other@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Email or username already registered"));

        assertThat(userRepository.count()).isEqualTo(1);
    }

    private ResultActions register(String username, String email) throws Exception {
        return mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"%s","email":"%s","password":"Carol-password1","firstName":"Carol","lastName":"Doe"}"""
                .formatted(username, email)));
    }
}
