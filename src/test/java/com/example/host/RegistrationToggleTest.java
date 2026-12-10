package com.example.host;

import com.enokdev.spring_boot_starter_auth.config.AuthProperties;
import com.enokdev.spring_boot_starter_auth.config.SecurityConfig;
import com.enokdev.spring_boot_starter_auth.controllers.RegistrationController;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * L'inscription libre est active par défaut (compatibilité 1.x) et désactivable par
 * {@code spring-boot-starter-auth.registration.enabled=false}.
 */
class RegistrationToggleTest {

    private static final String REGISTER_JSON = """
            {"username":"carol","email":"carol@example.com","password":"Carol-password1",
             "firstName":"Carol","lastName":"Doe"}""";

    @Nested
    @SpringBootTest(classes = HostApplication.class)
    @AutoConfigureMockMvc
    class EnabledByDefault {

        @Autowired
        MockMvc mockMvc;

        @Autowired
        UserRepository userRepository;

        @BeforeEach
        void clean() {
            userRepository.deleteAll();
        }

        @Test
        void registerCreatesUser() throws Exception {
            mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(REGISTER_JSON))
                    .andExpect(status().isOk());

            assertThat(userRepository.findByUsername("carol")).isPresent();
        }
    }

    @Nested
    @SpringBootTest(classes = HostApplication.class, properties = {
            "spring-boot-starter-auth.registration.enabled=false",
            "spring-boot-starter-auth.security.public-paths=/api/auth/register"})
    @AutoConfigureMockMvc
    class DisabledEvenIfListedAsPublicPath {

        @Autowired
        MockMvc mockMvc;

        @Test
        void registerStaysForbidden() throws Exception {
            mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(REGISTER_JSON))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @SpringBootTest(classes = HostApplication.class,
            properties = "spring-boot-starter-auth.registration.enabled=false")
    @AutoConfigureMockMvc
    class Disabled {

        @Autowired
        MockMvc mockMvc;

        @Autowired
        UserRepository userRepository;

        @Autowired
        AuthProperties authProperties;

        @BeforeEach
        void clean() {
            userRepository.deleteAll();
        }

        @Test
        void registerIsForbiddenAndCreatesNoUser() throws Exception {
            mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(REGISTER_JSON))
                    .andExpect(status().isForbidden());

            assertThat(userRepository.count()).isZero();
        }

        @Test
        void registrationEndpointNoLongerExists(@Autowired ApplicationContext context) {
            assertThat(context.getBeansOfType(RegistrationController.class)).isEmpty();
        }

        @Test
        void registerIsNoLongerAPublicPath() {
            assertThat(SecurityConfig.publicPaths(authProperties)).doesNotContain("/api/auth/register");
        }

        @Test
        void otherPublicEndpointsStayReachable() throws Exception {
            // Mauvais identifiants : le 401 vient du contrôleur de login (#13), pas de la chaîne de sécurité.
            String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"nobody\",\"password\":\"Whatever1\"}"))
                    .andReturn().getResponse().getContentAsString();

            assertThat(body).contains("Invalid username or password");
        }
    }
}
