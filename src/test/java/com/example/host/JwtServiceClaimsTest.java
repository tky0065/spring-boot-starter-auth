package com.example.host;

import com.enokdev.spring_boot_starter_auth.api.JwtClaimsCustomizer;
import com.enokdev.spring_boot_starter_auth.config.AuthProperties;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.AccessTokenIssuanceException;
import com.enokdev.spring_boot_starter_auth.services.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Émission de l'access token par {@link JwtService} : claims standard sans customizer, et protection des claims
 * réservés {@code sub}, {@code iat}, {@code exp}, {@code roles}.
 */
class JwtServiceClaimsTest {

    private static final String SECRET = "test-secret-key-for-integration-tests-only-0123456789";

    @Test
    void withoutCustomizerTheAccessTokenCarriesOnlyTheStandardClaims() {
        Claims claims = decode(new JwtService(properties()).generateToken(alice()));

        assertThat(claims.keySet()).containsExactlyInAnyOrder("sub", "iss", "iat", "exp", "roles");
        assertThat(claims.getSubject()).isEqualTo("alice");
        assertThat(claims.getIssuer()).isEqualTo("DCB");
        assertThat(claims.get("roles", List.class)).containsExactly("ROLE_USER");
    }

    @Test
    void emptyCustomizerListLeavesTheAccessTokenUnchanged() {
        Claims claims = decode(new JwtService(properties(), List.of()).generateToken(alice()));

        assertThat(claims.keySet()).containsExactlyInAnyOrder("sub", "iss", "iat", "exp", "roles");
    }

    @Test
    void customizerSeesTheStandardClaims() {
        JwtClaimsCustomizer copySubject = (user, claims) -> claims.put("copy", claims.get("sub") + "/" + user.getEmail());

        Claims claims = decode(new JwtService(properties(), List.of(copySubject)).generateToken(alice()));

        assertThat(claims.get("copy", String.class)).isEqualTo("alice/alice@example.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"sub", "iat", "exp", "roles"})
    void overridingAReservedClaimFailsExplicitly(String reserved) {
        JwtClaimsCustomizer offender = (user, claims) -> claims.put(reserved, new Date(0));
        JwtService jwtService = new JwtService(properties(), List.of(offender));

        assertThatThrownBy(() -> jwtService.generateToken(alice()))
                .isInstanceOf(AccessTokenIssuanceException.class)
                .hasMessageContaining("JwtClaimsCustomizer")
                .hasMessageContaining("'" + reserved + "'")
                .hasMessageContaining("reserved");
    }

    @Test
    void removingAReservedClaimFailsExplicitly() {
        JwtClaimsCustomizer offender = (user, claims) -> claims.remove("roles");
        JwtService jwtService = new JwtService(properties(), List.of(offender));

        assertThatThrownBy(() -> jwtService.generateToken(alice()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'roles'");
    }

    @Test
    @SuppressWarnings("unchecked")
    void mutatingReservedRolesInPlaceFailsExplicitly() {
        JwtClaimsCustomizer offender = (user, claims) -> ((java.util.Collection<String>) claims.get("roles")).add("ROLE_ADMIN");
        JwtService jwtService = new JwtService(properties(), List.of(offender));

        assertThatThrownBy(() -> jwtService.generateToken(alice()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'roles'");
    }

    @Test
    @SuppressWarnings("unchecked")
    void reputtingAReservedClaimWithTheSameValueIsAllowed() {
        JwtClaimsCustomizer sameValues = (user, claims) -> {
            claims.put("sub", user.getUsername());
            claims.put("roles", new java.util.HashSet<>((java.util.Collection<String>) claims.get("roles")));
            claims.put("iat", new Date(((Date) claims.get("iat")).getTime()));
        };

        Claims claims = decode(new JwtService(properties(), List.of(sameValues)).generateToken(alice()));

        assertThat(claims.getSubject()).isEqualTo("alice");
    }

    @Test
    void failingCustomizerIsReportedAsAnIssuanceFailure() {
        JwtClaimsCustomizer failing = (user, claims) -> {
            throw new IllegalArgumentException("boom");
        };
        JwtService jwtService = new JwtService(properties(), List.of(failing));

        assertThatThrownBy(() -> jwtService.generateToken(alice()))
                .isInstanceOf(AccessTokenIssuanceException.class)
                .hasRootCauseMessage("boom");
    }

    @Test
    void nonSerializableClaimIsReportedAsAnIssuanceFailure() {
        JwtClaimsCustomizer unserializable = (user, claims) -> claims.put("thread", Thread.currentThread());
        JwtService jwtService = new JwtService(properties(), List.of(unserializable));

        assertThatThrownBy(() -> jwtService.generateToken(alice()))
                .isInstanceOf(AccessTokenIssuanceException.class);
    }

    @Test
    void issuerIsNotReservedAndMayBeReplaced() {
        JwtClaimsCustomizer issuer = (user, claims) -> claims.put("iss", "my-host");

        Claims claims = decode(new JwtService(properties(), List.of(issuer)).generateToken(alice()));

        assertThat(claims.getIssuer()).isEqualTo("my-host");
    }

    private static AuthProperties properties() {
        AuthProperties properties = new AuthProperties();
        properties.getJwt().setSecret(SECRET);
        return properties;
    }

    private static AuthUser alice() {
        AuthUser user = new AuthUser();
        user.setUsername("alice");
        user.setEmail("alice@example.com");
        user.setRoles(Set.of("ROLE_USER"));
        return user;
    }

    private static Claims decode(String token) {
        return Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
