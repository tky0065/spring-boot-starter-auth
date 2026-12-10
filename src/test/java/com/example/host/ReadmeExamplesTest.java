package com.example.host;

import com.enokdev.spring_boot_starter_auth.config.AuthProperties;
import com.enokdev.spring_boot_starter_auth.config.OAuth2Properties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Les exemples de configuration du README démarrent l'application hôte de test, et chaque propriété de la 2.0 y
 * est documentée avec sa valeur par défaut.
 * <p>
 * Les exemples sont les fichiers {@code src/test/resources/readme/*.properties}, que le README reproduit à
 * l'identique. L'application démarre avec le fichier seul ({@code spring.config.location}) : le test ne fournit que
 * la datasource H2 (à la place de PostgreSQL) et les variables d'environnement {@code ${…}} de l'exemple.
 */
class ReadmeExamplesTest {

    private static final Pattern ENV_PLACEHOLDER = Pattern.compile("\\$\\{([A-Z][A-Z0-9_]*)}");
    private static final Pattern VALUE_ANNOTATION = Pattern.compile("@Value\\(\"\\$\\{([^:}]+)(?::([^}]*))?}\"\\)");

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void readmeReproducesTheExampleFiles() {
        for (String example : List.of("minimal", "complete")) {
            assertThat(MarkdownBlocks.block(MarkdownBlocks.README, "readme-example:" + example))
                    .as(example)
                    .isEqualTo(MarkdownBlocks.read(exampleFile(example)));
        }
    }

    @Test
    void minimalExampleStartsTheHostApplication() throws Exception {
        try (ConfigurableApplicationContext context = start("minimal")) {
            assertThat(context.getEnvironment().getProperty("spring.application.name"))
                    .as("the test application.properties must not be loaded").isNull();
            assertThat(context.getBeanProvider(JavaMailSender.class).getIfAvailable()).isNull();

            assertThat(post(context, "/api/auth/login", "{\"username\":\"nobody\",\"password\":\"Wrong-password1\"}")
                    .statusCode()).isEqualTo(401);
            assertThat(get(context, "/api/auth/current-user").statusCode()).isEqualTo(401);
        }
    }

    @Test
    void completeExampleStartsTheHostApplication() throws Exception {
        try (ConfigurableApplicationContext context = start("complete")) {
            assertThat(context.getEnvironment().getProperty("spring.application.name")).isNull();
            AuthProperties properties = context.getBean(AuthProperties.class);
            assertThat(properties.getJwt().getAccessTokenTtl()).isEqualTo(Duration.ofMinutes(10));
            assertThat(properties.getJwt().getRefreshTokenTtl()).isEqualTo(Duration.ofDays(30));
            assertThat(properties.getRegistration().isEnabled()).isFalse();
            assertThat(context.getBean(OAuth2Properties.class).isEnabled()).isTrue();
            assertThat(context.getBean(ClientRegistrationRepository.class).findByRegistrationId("github")).isNotNull();
            assertThat(context.getBeanProvider(JavaMailSender.class).getIfAvailable()).isNotNull();

            assertThat(post(context, "/api/auth/login", "{\"username\":\"nobody\",\"password\":\"Wrong-password1\"}")
                    .statusCode()).isEqualTo(401);
            assertThat(post(context, "/api/auth/register", "{}").statusCode())
                    .as("registration disabled").isEqualTo(403);
            assertThat(get(context, "/api/public/anything").statusCode())
                    .as("public path without handler: 404, not 401").isEqualTo(404);
            HttpResponse<String> authorize = get(context, "/oauth2/authorize/google");
            assertThat(authorize.statusCode()).isEqualTo(302);
            assertThat(authorize.headers().firstValue("Location").orElseThrow())
                    .startsWith("https://accounts.google.com/")
                    .contains("redirect_uri=http://localhost:" + port(context) + "/oauth2/callback/google");
        }
    }

    /**
     * Chaque propriété typée du starter et chaque clé {@code @Value} de {@code src/main} figure dans le tableau des
     * propriétés du README, avec sa valeur par défaut.
     */
    @Test
    void readmeDocumentsEveryPropertyWithItsDefault() throws IOException {
        Map<String, String> expectedRows = new LinkedHashMap<>();
        typedProperties(new AuthProperties(), expectedRows);
        typedProperties(new OAuth2Properties(), expectedRows);
        try (Stream<Path> sources = Files.walk(Path.of("src", "main", "java"))) {
            for (Path source : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher matcher = VALUE_ANNOTATION.matcher(Files.readString(source, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    expectedRows.put(matcher.group(1),
                            matcher.group(2) == null ? "aucun" : "`" + matcher.group(2) + "`");
                }
            }
        }
        assertThat(expectedRows).containsKeys("spring-boot-starter-auth.jwt.secret",
                "spring-boot-starter-auth.oauth2.enabled", "app.base-url", "spring-boot-starter-auth.cors.max-age");

        String readme = MarkdownBlocks.read(MarkdownBlocks.README);
        expectedRows.forEach((key, defaultValue) ->
                assertThat(readme).as(key).contains("| `" + key + "` | " + defaultValue));
    }

    private static void typedProperties(Object properties, Map<String, String> rows) {
        ConfigurationProperties annotation = properties.getClass().getAnnotation(ConfigurationProperties.class);
        String prefix = annotation.prefix().isEmpty() ? annotation.value() : annotation.prefix();
        collect(prefix, properties, properties.getClass(), rows);
    }

    /**
     * Les champs dont le type est une classe imbriquée de la classe de propriétés sont des groupes ; les autres
     * sont des propriétés.
     */
    private static void collect(String prefix, Object target, Class<?> root, Map<String, String> rows) {
        for (Field field : target.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            field.setAccessible(true);
            Object value;
            try {
                value = field.get(target);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
            String key = prefix + "." + kebab(field.getName());
            if (field.getType().getEnclosingClass() == root) {
                collect(key, value, root, rows);
            } else {
                rows.put(key, defaultCell(value));
            }
        }
    }

    private static String defaultCell(Object value) {
        if (value == null) {
            return "aucun";
        }
        if (value instanceof Collection<?> collection && collection.isEmpty()) {
            return "vide";
        }
        if (value instanceof Duration duration) {
            return "`" + shortDuration(duration) + "`";
        }
        return "`" + value + "`";
    }

    private static String shortDuration(Duration duration) {
        if (duration.toDays() > 0 && duration.equals(Duration.ofDays(duration.toDays()))) {
            return duration.toDays() + "d";
        }
        if (duration.toHours() > 0 && duration.equals(Duration.ofHours(duration.toHours()))) {
            return duration.toHours() + "h";
        }
        if (duration.toMinutes() > 0 && duration.equals(Duration.ofMinutes(duration.toMinutes()))) {
            return duration.toMinutes() + "m";
        }
        return duration.toSeconds() + "s";
    }

    private static String kebab(String camelCase) {
        return camelCase.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT);
    }

    private static Path exampleFile(String example) {
        return Path.of("src", "test", "resources", "readme", example + ".properties");
    }

    private static ConfigurableApplicationContext start(String example) {
        List<String> args = new ArrayList<>(List.of(
                "--spring.config.location=classpath:readme/" + example + ".properties",
                "--spring.datasource.url=jdbc:h2:mem:readme-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1",
                "--spring.datasource.username=sa",
                "--spring.datasource.password="));
        Matcher placeholders = ENV_PLACEHOLDER.matcher(MarkdownBlocks.read(exampleFile(example)));
        while (placeholders.find()) {
            String name = placeholders.group(1);
            args.add("--" + name + "=" + (name.equals("JWT_SECRET")
                    ? "readme-example-secret-of-at-least-32-bytes" : "readme-" + name.toLowerCase(Locale.ROOT)));
        }
        return new SpringApplicationBuilder(HostApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0")
                .run(args.toArray(String[]::new));
    }

    private static int port(ConfigurableApplicationContext context) {
        return Integer.parseInt(context.getEnvironment().getRequiredProperty("local.server.port"));
    }

    private HttpResponse<String> get(ConfigurableApplicationContext context, String path) throws Exception {
        return http.send(HttpRequest.newBuilder(uri(context, path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(ConfigurableApplicationContext context, String path, String json)
            throws Exception {
        return http.send(HttpRequest.newBuilder(uri(context, path))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static URI uri(ConfigurableApplicationContext context, String path) {
        return URI.create("http://localhost:" + port(context) + path);
    }
}
