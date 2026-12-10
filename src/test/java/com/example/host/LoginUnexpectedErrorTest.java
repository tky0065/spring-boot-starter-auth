package com.example.host;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.controllers.AuthController;
import com.enokdev.spring_boot_starter_auth.dtos.ErrorResponse;
import com.enokdev.spring_boot_starter_auth.dtos.LoginRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Une erreur inattendue pendant le login donne un 500 générique, jamais un 200 ni le message interne.
 */
class LoginUnexpectedErrorTest {

    @Test
    void unexpectedErrorGivesAGeneric500() {
        IAuthService authService = mock(IAuthService.class);
        when(authService.login(any())).thenThrow(new IllegalStateException("secret internal detail"));
        LoginRequest request = new LoginRequest();
        request.setUsername("alice");
        request.setPassword("Whatever1");

        ResponseEntity<?> response = new AuthController(authService).login(request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isInstanceOf(ErrorResponse.class);
        assertThat(((ErrorResponse) response.getBody()).getMessage())
                .isEqualTo("An error occurred during login")
                .doesNotContain("secret");
    }
}
