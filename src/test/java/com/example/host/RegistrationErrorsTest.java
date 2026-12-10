package com.example.host;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.api.IEmailService;
import com.enokdev.spring_boot_starter_auth.controllers.RegistrationController;
import com.enokdev.spring_boot_starter_auth.dtos.ErrorResponse;
import com.enokdev.spring_boot_starter_auth.dtos.RegisterRequest;
import com.enokdev.spring_boot_starter_auth.exeption.EmailSendException;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Codes de {@code POST /api/auth/register} : 400 pour un corps invalide, un e-mail déjà inscrit ou un identifiant
 * déjà pris ; 500 générique pour toute autre erreur, sans compte créé (inscription transactionnelle).
 */
@SpringBootTest(classes = HostApplication.class)
@AutoConfigureMockMvc
class RegistrationErrorsTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoBean
    IEmailService emailService;

    @BeforeEach
    void clean() {
        reset(emailService);
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM login_history");
        userRepository.deleteAll();
    }

    @Test
    void duplicateEmailGives400() throws Exception {
        register("carol", "carol@example.com").andExpect(status().isOk());

        register("carol2", "carol@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Email already registered"));
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void duplicateUsernameGives400() throws Exception {
        register("carol", "carol@example.com").andExpect(status().isOk());

        register("carol", "other@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Username already taken"));
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void invalidBodyGives400() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"carol\",\"email\":\"not-an-email\",\"password\":\"x\"}"))
                .andExpect(status().isBadRequest());
        assertThat(userRepository.count()).isZero();
    }

    @Test
    void confirmationEmailFailureGivesAGeneric500AndCreatesNoAccount() throws Exception {
        doThrow(new EmailSendException("smtp secret detail", new RuntimeException()))
                .when(emailService).sendConfirmationEmail(anyString(), anyString());

        String body = register("carol", "carol@example.com")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An error occurred during registration"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("smtp");
        assertThat(userRepository.count()).isZero();
    }

    @Test
    void unexpectedErrorGivesAGeneric500() {
        IAuthService authService = mock(IAuthService.class);
        when(authService.register(any())).thenThrow(new IllegalStateException("secret internal detail"));

        ResponseEntity<?> response = new RegistrationController(authService).register(new RegisterRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isInstanceOf(ErrorResponse.class);
        assertThat(((ErrorResponse) response.getBody()).getMessage())
                .isEqualTo("An error occurred during registration");
    }

    private ResultActions register(String username, String email) throws Exception {
        return mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"%s","email":"%s","password":"Carol-password1","firstName":"Carol","lastName":"Doe"}"""
                .formatted(username, email)));
    }
}
