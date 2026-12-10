package com.example.claimsfailure;

import com.enokdev.spring_boot_starter_auth.api.JwtClaimsCustomizer;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.util.Map;

/**
 * Application hôte dont le {@link JwtClaimsCustomizer} peut, à la demande, lever une exception ou écraser un claim
 * réservé : l'émission de l'access token échoue alors.
 */
@SpringBootApplication
public class FailingClaimsApplication {

    @Bean
    SwitchableCustomizer switchableCustomizer() {
        return new SwitchableCustomizer();
    }

    public enum Mode { OK, THROW, OVERRIDE_RESERVED }

    public static class SwitchableCustomizer implements JwtClaimsCustomizer {

        private volatile Mode mode = Mode.OK;

        public void setMode(Mode mode) {
            this.mode = mode;
        }

        @Override
        public void customize(AuthUser user, Map<String, Object> claims) {
            switch (mode) {
                case THROW -> throw new IllegalArgumentException("SwitchableCustomizer secret failure detail");
                case OVERRIDE_RESERVED -> claims.put("sub", "someone-else");
                case OK -> claims.put("tenant", "acme");
            }
        }
    }
}
