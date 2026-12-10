package com.example.host;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L'artefact publié n'est pas une application (ADR-0002) et se charge par auto-configuration.
 */
class StarterArtifactTest {

    private static final Path MAIN_CLASSES = Path.of("target", "classes");

    @Test
    void starterDeclaresNoSpringBootApplication() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(SpringBootApplication.class));

        assertThat(scanner.findCandidateComponents("com.enokdev.spring_boot_starter_auth")).isEmpty();
    }

    @Test
    void starterShipsNoApplicationPropertiesNorSpringFactories() {
        assertThat(MAIN_CLASSES.resolve("application.properties")).doesNotExist();
        assertThat(MAIN_CLASSES.resolve("META-INF/spring.factories")).doesNotExist();
    }

    @Test
    void autoConfigurationIsDeclaredInImportsFile() throws IOException {
        Path imports = MAIN_CLASSES.resolve(
                "META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports");

        assertThat(imports).exists();
        assertThat(Files.readAllLines(imports))
                .contains("com.enokdev.spring_boot_starter_auth.config.AuthAutoConfiguration");
    }
}
