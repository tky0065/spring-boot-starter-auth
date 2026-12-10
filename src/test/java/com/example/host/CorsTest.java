package com.example.host;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;

/**
 * CORS (#14) : le starter n'applique de règle qu'à ses propres chemins ({@code /api/auth/**}), et seulement pour les
 * origines configurées. Les routes de l'hôte suivent la politique de l'hôte.
 */
class CorsTest {

    private static final String STARTER_PATH = "/api/auth/login";
    private static final String PROTECTED_STARTER_PATH = "/api/auth/current-user";
    private static final String HOST_PATH = "/api/custom/hello";
    private static final String ALLOWED = "https://app.example.com";
    private static final String OTHER = "https://evil.example.org";

    static MockHttpServletResponse preflight(MockMvc mockMvc, String path, String origin) throws Exception {
        return mockMvc.perform(options(path)
                        .header(HttpHeaders.ORIGIN, origin)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type"))
                .andReturn().getResponse();
    }

    @Nested
    @SpringBootTest(classes = HostApplication.class)
    @AutoConfigureMockMvc
    class WithoutConfiguration {

        @Autowired
        MockMvc mockMvc;

        @Test
        void anyOriginIsRefusedOnStarterPaths() throws Exception {
            MockHttpServletResponse response = preflight(mockMvc, STARTER_PATH, OTHER);
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS)).isNull();
        }

        @Test
        void noCorsRuleIsAppliedToHostPaths() throws Exception {
            MockHttpServletResponse response = preflight(mockMvc, HOST_PATH, OTHER);
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS)).isNull();
        }
    }

    @Nested
    @SpringBootTest(classes = HostApplication.class,
            properties = "spring-boot-starter-auth.cors.allowed-origins=" + ALLOWED)
    @AutoConfigureMockMvc
    class WithConfiguredOrigins {

        @Autowired
        MockMvc mockMvc;

        @Test
        void configuredOriginIsAllowedWithCredentialsOnStarterPaths() throws Exception {
            for (String path : new String[]{STARTER_PATH, PROTECTED_STARTER_PATH, "/api/auth/1/login-history"}) {
                MockHttpServletResponse response = preflight(mockMvc, path, ALLOWED);
                assertThat(response.getStatus()).as(path).isEqualTo(200);
                assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).as(path).isEqualTo(ALLOWED);
                assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS)).as(path)
                        .isEqualTo("true");
                assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS)).as(path).contains("POST");
            }
        }

        @Test
        void otherOriginIsRefusedOnStarterPaths() throws Exception {
            MockHttpServletResponse response = preflight(mockMvc, STARTER_PATH, OTHER);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
        }

        @Test
        void starterConfigurationIsNotAppliedToHostPaths() throws Exception {
            MockHttpServletResponse response = preflight(mockMvc, HOST_PATH, ALLOWED);
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
        }
    }

    @Nested
    @SpringBootTest(classes = {HostApplication.class, HostCorsPolicy.class})
    @AutoConfigureMockMvc
    class WithHostPolicy {

        @Autowired
        MockMvc mockMvc;

        @Test
        void hostPolicyAppliesToHostPaths() throws Exception {
            MockHttpServletResponse response = preflight(mockMvc, HOST_PATH, HostCorsPolicy.HOST_ORIGIN);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
                    .isEqualTo(HostCorsPolicy.HOST_ORIGIN);
        }

        @Test
        void hostPolicyLeavesStarterPathsClosed() throws Exception {
            MockHttpServletResponse response = preflight(mockMvc, STARTER_PATH, HostCorsPolicy.HOST_ORIGIN);
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class HostCorsPolicy {

        static final String HOST_ORIGIN = "https://host.example.com";

        @Bean
        WebMvcConfigurer hostCors() {
            return new WebMvcConfigurer() {
                @Override
                public void addCorsMappings(CorsRegistry registry) {
                    registry.addMapping("/api/custom/**").allowedOrigins(HOST_ORIGIN).allowedMethods("GET", "POST");
                }
            };
        }
    }

    @Test
    void wildcardOriginWithCredentialsFailsAtStartup() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(HostApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0")
                .run("--spring-boot-starter-auth.cors.allowed-origins=*"))
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring-boot-starter-auth.cors.allowed-origins")
                .hasMessageContaining("spring-boot-starter-auth.cors.allow-credentials");
    }

    @Nested
    @SpringBootTest(classes = HostApplication.class, properties = {
            "spring-boot-starter-auth.cors.allowed-origins=*",
            "spring-boot-starter-auth.cors.allow-credentials=false"})
    @AutoConfigureMockMvc
    class WildcardWithoutCredentials {

        @Autowired
        MockMvc mockMvc;

        @Test
        void anyOriginIsAllowedWithoutCredentialsOnStarterPaths() throws Exception {
            MockHttpServletResponse response = preflight(mockMvc, STARTER_PATH, OTHER);
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isEqualTo("*");
            assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS)).isNull();
        }

        @Test
        void hostPathsStayUntouched() throws Exception {
            assertThat(preflight(mockMvc, HOST_PATH, OTHER).getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
                    .isNull();
        }
    }
}
