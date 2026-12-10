package com.example.host;

import com.enokdev.spring_boot_starter_auth.config.AuthAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chaque bean déclaré par le starter cède la place à un bean équivalent de l'application hôte.
 */
class ConditionalBeansTest {

    @Test
    void everyStarterBeanIsConditionalOnMissingBean() {
        List<String> unconditional = new ArrayList<>();
        for (Class<?> configuration : starterConfigurations()) {
            for (Method method : configuration.getDeclaredMethods()) {
                if (AnnotatedElementUtils.hasAnnotation(method, Bean.class)
                        && !AnnotatedElementUtils.hasAnnotation(method, ConditionalOnMissingBean.class)) {
                    unconditional.add(configuration.getSimpleName() + "#" + method.getName());
                }
            }
        }

        assertThat(unconditional).isEmpty();
    }

    @Test
    void starterDeclaresBeansThroughConfigurationOnly() {
        assertThat(starterConfigurations()).hasSizeGreaterThan(1);
    }

    private static List<Class<?>> starterConfigurations() {
        List<Class<?>> configurations = new ArrayList<>();
        configurations.add(AuthAutoConfiguration.class);
        configurations.addAll(Arrays.asList(AuthAutoConfiguration.class.getDeclaredClasses()));
        Import imports = AuthAutoConfiguration.class.getAnnotation(Import.class);
        if (imports != null) {
            configurations.addAll(Arrays.asList(imports.value()));
        }
        return configurations;
    }
}
