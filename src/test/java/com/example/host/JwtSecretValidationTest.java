package com.example.host;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtSecretValidationTest {

    private static final String SECRET_PROPERTY = "spring-boot-starter-auth.jwt.secret";

    private ConfigurableApplicationContext start(String secretValue) {
        return new SpringApplicationBuilder(HostApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0")
                // argument de ligne de commande : prioritaire sur le secret de application.properties de test
                .run("--" + SECRET_PROPERTY + "=" + secretValue);
    }

    @Test
    void startupFailsWithoutSecret() {
        assertThatThrownBy(() -> start(""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(SECRET_PROPERTY);
    }

    @Test
    void startupFailsWithSecretShorterThan256Bits() {
        assertThatThrownBy(() -> start("a".repeat(31)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(SECRET_PROPERTY)
                .hasMessageContaining("256");
    }

    @Test
    void startupSucceedsWith256BitSecret() {
        try (ConfigurableApplicationContext context = start("a".repeat(32))) {
            assertThat(context.isRunning()).isTrue();
        }
    }
}
