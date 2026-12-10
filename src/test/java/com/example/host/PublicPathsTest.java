package com.example.host;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PublicPathsTest {

    @Nested
    @SpringBootTest(classes = HostApplication.class)
    @AutoConfigureMockMvc
    class DefaultPublicPaths {

        @Autowired
        MockMvc mockMvc;

        @Test
        void authenticationFlowEndpointsAreReachableWithoutToken() throws Exception {
            // Mauvais identifiants : le 401 vient du contrôleur de login (#13), pas de la chaîne de sécurité.
            mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"nobody\",\"password\":\"Whatever1\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid username or password"));
            assertNotUnauthorized(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("{}"));
            assertNotUnauthorized(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON).content("{}"));
            assertNotUnauthorized(get("/api/auth/confirm-email").param("token", "unknown"));
            assertNotUnauthorized(post("/api/auth/forgot-password").param("email", "nobody@example.com"));
            assertNotUnauthorized(post("/api/auth/reset-password").param("token", "unknown")
                    .param("newPassword", "New-password1"));
        }

        @Test
        void hostEndpointIsProtectedByDefault() throws Exception {
            mockMvc.perform(get("/api/custom/hello")).andExpect(status().isUnauthorized());
        }

        private void assertNotUnauthorized(RequestBuilder request) throws Exception {
            int status = mockMvc.perform(request).andReturn().getResponse().getStatus();
            assertThat(status).as("status").isNotIn(401, 403);
        }
    }

    @Nested
    @SpringBootTest(classes = HostApplication.class,
            properties = "spring-boot-starter-auth.security.public-paths=/api/custom/**")
    @AutoConfigureMockMvc
    class ConfiguredPublicPaths {

        @Autowired
        MockMvc mockMvc;

        @Test
        void configuredPathIsReachableWithoutToken() throws Exception {
            mockMvc.perform(get("/api/custom/hello"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("hello"));
        }

        @Test
        void otherProtectedEndpointsStayProtected() throws Exception {
            mockMvc.perform(get("/api/auth/current-user")).andExpect(status().isUnauthorized());
        }
    }
}
