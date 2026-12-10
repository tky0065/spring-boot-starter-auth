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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Un utilisateur n'agit que sur son propre profil et son propre historique de connexion (#12).
 */
@SpringBootTest(classes = HostApplication.class)
@AutoConfigureMockMvc
class UserOwnershipTest {

    private static final String PASSWORD = "Correct-password1";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    LoginHistoryRepository loginHistoryRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    private Long aliceId;
    private Long bobId;

    @BeforeEach
    void createUsers() {
        loginHistoryRepository.deleteAll();
        userRepository.deleteAll();
        aliceId = createUser("alice");
        bobId = createUser("bob");
    }

    @Test
    void cannotUpdateAnotherUsersProfile() throws Exception {
        mockMvc.perform(asAlice(put("/api/auth/" + bobId + "/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Hacked\"}")))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findById(bobId).orElseThrow().getFirstName()).isNotEqualTo("Hacked");
    }

    @Test
    void cannotReadAnotherUsersLoginHistory() throws Exception {
        mockMvc.perform(asAlice(get("/api/auth/" + bobId + "/login-history")))
                .andExpect(status().isForbidden());
    }

    @Test
    void unknownUserIdIsForbiddenToo() throws Exception {
        mockMvc.perform(asAlice(get("/api/auth/" + (bobId + 1000) + "/login-history")))
                .andExpect(status().isForbidden());
    }

    @Test
    void canUpdateOwnProfile() throws Exception {
        mockMvc.perform(asAlice(put("/api/auth/" + aliceId + "/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Alice\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(aliceId))
                .andExpect(jsonPath("$.firstName").value("Alice"));

        assertThat(userRepository.findById(aliceId).orElseThrow().getFirstName()).isEqualTo("Alice");
    }

    @Test
    void canReadOwnLoginHistory() throws Exception {
        mockMvc.perform(asAlice(get("/api/auth/" + aliceId + "/login-history")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    private Long createUser(String username) {
        AuthUser user = new AuthUser();
        user.setUsername(username);
        user.setEmail(username + "@example.com");
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setRoles(Set.of("ROLE_USER"));
        return userRepository.save(user).getId();
    }

    private MockHttpServletRequestBuilder asAlice(MockHttpServletRequestBuilder request) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.token");
        return request.header("Authorization", "Bearer " + token);
    }
}
