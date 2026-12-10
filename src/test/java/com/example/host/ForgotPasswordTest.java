package com.example.host;

import com.enokdev.spring_boot_starter_auth.api.IEmailService;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.oauth2.AuthProvider;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * {@code POST /api/auth/forgot-password} ne révèle pas l'existence d'un compte (#16) : même statut et même corps
 * pour un e-mail connu ou inconnu ; l'e-mail de réinitialisation ne part que pour un compte local actif.
 */
@SpringBootTest(classes = HostApplication.class)
@AutoConfigureMockMvc
class ForgotPasswordTest {

    private static final String KNOWN = "dave@example.com";
    private static final String UNKNOWN = "nobody@example.com";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    IEmailService emailService;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM login_history");
        userRepository.deleteAll();
        clearInvocations(emailService);
    }

    private void createUser(Consumer<AuthUser> change) {
        AuthUser user = new AuthUser();
        user.setUsername("dave");
        user.setEmail(KNOWN);
        user.setPassword("{noop}irrelevant");
        user.setEmailVerified(true);
        change.accept(user);
        userRepository.save(user);
    }

    private MvcResult forgot(String email) throws Exception {
        return mockMvc.perform(post("/api/auth/forgot-password").param("email", email)).andReturn();
    }

    private static void assertSameResponse(MvcResult known, MvcResult unknown) throws Exception {
        assertThat(known.getResponse().getStatus()).isEqualTo(200);
        assertThat(unknown.getResponse().getStatus()).isEqualTo(known.getResponse().getStatus());
        assertThat(unknown.getResponse().getContentAsString()).isEqualTo(known.getResponse().getContentAsString());
        assertThat(unknown.getResponse().getContentType()).isEqualTo(known.getResponse().getContentType());
    }

    @Test
    void knownAndUnknownEmailsGetTheSameResponseAndOnlyTheKnownOneGetsAnEmail() throws Exception {
        createUser(user -> { });

        MvcResult known = forgot(KNOWN);
        MvcResult unknown = forgot(UNKNOWN);

        assertSameResponse(known, unknown);
        verify(emailService).sendPasswordResetEmail(eq(KNOWN), anyString());
        verify(emailService, never()).sendPasswordResetEmail(eq(UNKNOWN), anyString());
        assertThat(userRepository.findByEmail(KNOWN).orElseThrow().getResetToken()).isNotBlank();
    }

    @Test
    void mailFailureGetsTheSameResponse() throws Exception {
        createUser(user -> { });
        doThrow(new RuntimeException("SMTP down")).when(emailService).sendPasswordResetEmail(eq(KNOWN), anyString());

        assertSameResponse(forgot(KNOWN), forgot(UNKNOWN));
        verify(emailService).sendPasswordResetEmail(eq(KNOWN), anyString());
    }

    @Test
    void oauth2AccountGetsNoEmailAndTheSameResponse() throws Exception {
        createUser(user -> {
            user.setProvider(AuthProvider.GOOGLE);
            user.setProviderId("google-123");
            user.setPassword(null);
        });

        assertSameResponse(forgot(KNOWN), forgot(UNKNOWN));
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
        assertThat(userRepository.findByEmail(KNOWN).orElseThrow().getResetToken()).isNull();
    }

    @Test
    void disabledAccountGetsNoEmailAndTheSameResponse() throws Exception {
        createUser(user -> user.setEnabled(false));

        assertSameResponse(forgot(KNOWN), forgot(UNKNOWN));
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
        assertThat(userRepository.findByEmail(KNOWN).orElseThrow().getResetToken()).isNull();
    }
}
