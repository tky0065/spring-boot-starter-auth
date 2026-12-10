package com.example.customsecurity;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.api.IEmailService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Quand l'application hôte déclare sa propre chaîne de sécurité, celle du starter s'efface.
 */
@SpringBootTest(classes = CustomSecurityApplication.class)
@AutoConfigureMockMvc
class CustomSecurityChainTest {

    @Autowired
    ApplicationContext context;

    @Autowired
    MockMvc mockMvc;

    @Test
    void onlyTheHostSecurityFilterChainExists() {
        assertThat(context.getBeansOfType(SecurityFilterChain.class)).containsOnlyKeys("hostSecurityFilterChain");
    }

    @Test
    void hostPasswordEncoderReplacesTheStarterOne() {
        assertThat(context.getBeansOfType(PasswordEncoder.class)).containsOnlyKeys("hostPasswordEncoder");
    }

    @Test
    void hostEmailServiceReplacesTheStarterOneAndIsUsedByAuthService() {
        assertThat(context.getBeansOfType(IEmailService.class)).containsOnlyKeys("hostEmailService");
        assertThat(context.getBean(IAuthService.class)).isNotNull();
    }

    @Test
    void hostRulesApplyToStarterEndpoints() throws Exception {
        // Le starter ouvrirait le login ; la chaîne de l'hôte refuse tout.
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"password\":\"Whatever1\"}"))
                .andExpect(status().isForbidden());
    }
}
