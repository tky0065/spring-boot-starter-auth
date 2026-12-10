package com.example.host;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;

/**
 * Sans configuration OAuth2, le starter démarre ; OAuth2 activé sans fournisseur échoue avec un message clair.
 */
@ExtendWith(OutputCaptureExtension.class)
class OAuth2StartupTest {

    private ConfigurableApplicationContext start(String... args) {
        return new SpringApplicationBuilder(HostApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0")
                .run(args);
    }

    @Test
    void startsWithoutAnyOAuth2Configuration() {
        try (ConfigurableApplicationContext context = start()) {
            assertThat(context.isRunning()).isTrue();
            assertThat(context.getBeanProvider(ClientRegistrationRepository.class).getIfAvailable()).isNull();
        }
    }

    @Test
    void startsWithProviderRegistrationsWhileOAuth2StaysDisabled() {
        try (ConfigurableApplicationContext context = start(
                "--spring.security.oauth2.client.registration.google.client-id=id",
                "--spring.security.oauth2.client.registration.google.client-secret=secret")) {
            assertThat(context.isRunning()).isTrue();
        }
    }

    @Test
    void enablingOAuth2WithoutProviderRegistrationFailsClearly() {
        assertThatThrownBy(() -> start("--spring-boot-starter-auth.oauth2.enabled=true"))
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring-boot-starter-auth.oauth2.enabled")
                .hasMessageContaining("spring.security.oauth2.client.registration");
    }

    private static final String[] GOOGLE = {
            "--spring-boot-starter-auth.oauth2.enabled=true",
            "--spring.security.oauth2.client.registration.google.client-id=id",
            "--spring.security.oauth2.client.registration.google.client-secret=secret"};

    private static String[] with(String... extra) {
        String[] args = Arrays.copyOf(GOOGLE, GOOGLE.length + extra.length);
        System.arraycopy(extra, 0, args, GOOGLE.length, extra.length);
        return args;
    }

    @Test
    void malformedAuthorizedRedirectUriFailsClearlyAtStartup() {
        assertThatThrownBy(() -> start(with(
                "--spring-boot-starter-auth.oauth2.authorized-redirect-uris=app.example.com/callback")))
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring-boot-starter-auth.oauth2.authorized-redirect-uris")
                .hasMessageContaining("app.example.com/callback");
    }

    @Test
    void plainHttpRedirectToANonLoopbackHostIsWarnedAtStartup(CapturedOutput output) {
        try (ConfigurableApplicationContext context = start(with(
                "--spring-boot-starter-auth.oauth2.success-url=http://app.example.com/welcome",
                "--spring-boot-starter-auth.oauth2.authorized-redirect-uris="
                        + "http://localhost:3000/cb,http://127.0.0.1/cb,https://secure.example.com/cb,"
                        + "http://plain.example.com/cb"))) {
            assertThat(context.isRunning()).isTrue();
        }
        assertThat(output.getOut()).contains("WARN")
                .contains("URL http://app.example.com/welcome uses plain http")
                .contains("URL http://plain.example.com/cb uses plain http")
                .doesNotContain("URL http://localhost:3000/cb uses")
                .doesNotContain("URL http://127.0.0.1/cb uses")
                .doesNotContain("URL https://secure.example.com/cb uses");
    }
}
