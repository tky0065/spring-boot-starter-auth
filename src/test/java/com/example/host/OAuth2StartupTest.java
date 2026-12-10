package com.example.host;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Sans configuration OAuth2, le starter démarre ; OAuth2 activé sans fournisseur échoue avec un message clair.
 */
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
}
