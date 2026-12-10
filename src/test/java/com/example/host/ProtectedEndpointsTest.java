package com.example.host;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.repositories.LoginHistoryRepository;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Utilisateur courant, profil, historique de connexion et logout exigent un access token.
 */
@SpringBootTest(classes = HostApplication.class)
@AutoConfigureMockMvc
class ProtectedEndpointsTest {

    private static final String PASSWORD = "Correct-password1";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    LoginHistoryRepository loginHistoryRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    private Long userId;

    @BeforeEach
    void createUser() {
        loginHistoryRepository.deleteAll();
        userRepository.deleteAll();
        AuthUser user = new AuthUser();
        user.setUsername("bob");
        user.setEmail("bob@example.com");
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setRoles(Set.of("ROLE_USER"));
        userId = userRepository.save(user).getId();
    }

    @Test
    void currentUserRequiresToken() throws Exception {
        mockMvc.perform(get("/api/auth/current-user")).andExpect(status().isUnauthorized());
    }

    @Test
    void profileUpdateRequiresToken() throws Exception {
        mockMvc.perform(put("/api/auth/" + userId + "/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Bob\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginHistoryRequiresToken() throws Exception {
        mockMvc.perform(get("/api/auth/" + userId + "/login-history")).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRequiresToken() throws Exception {
        mockMvc.perform(post("/api/auth/logout")).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownNonPublicPathIsUnauthorizedWithoutToken() throws Exception {
        mockMvc.perform(get("/api/does-not-exist")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/auth/current-user").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void currentUserWorksWithValidToken() throws Exception {
        mockMvc.perform(withToken(get("/api/auth/current-user")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("bob"));
    }

    @Test
    void logoutWorksWithValidToken() throws Exception {
        mockMvc.perform(withToken(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"any\"}")))
                .andExpect(status().is2xxSuccessful());
    }

    private RequestBuilder withToken(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"bob\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.token");
        return request.header("Authorization", "Bearer " + token);
    }
}
