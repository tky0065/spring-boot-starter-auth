package com.enokdev.spring_boot_starter_auth.services;

import com.enokdev.spring_boot_starter_auth.api.JwtClaimsCustomizer;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.AccessTokenIssuanceException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import com.enokdev.spring_boot_starter_auth.config.AuthProperties;
import com.enokdev.spring_boot_starter_auth.config.JwtSecret;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.userdetails.UserDetails;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

public class JwtService {

    /**
     * Claims que les {@link JwtClaimsCustomizer} ne peuvent ni modifier ni retirer.
     */
    public static final List<String> RESERVED_CLAIMS = List.of("sub", "iat", "exp", "roles");

    private static final String ISSUER = "DCB";

    private final SecretKey signingKey;
    private final Duration accessTokenTtl;
    private final Supplier<List<JwtClaimsCustomizer>> claimsCustomizers;

    public JwtService(AuthProperties authProperties) {
        this(authProperties, List.of());
    }

    /**
     * @param claimsCustomizers customizers appliqués à chaque émission, dans l'ordre de la liste
     */
    public JwtService(AuthProperties authProperties, List<JwtClaimsCustomizer> claimsCustomizers) {
        this(authProperties, constant(List.copyOf(claimsCustomizers)));
    }

    /**
     * Les customizers sont résolus à chaque émission (dans l'ordre {@code @Order}), pas à la construction : un
     * customizer peut ainsi dépendre de beans qui dépendent eux-mêmes de {@code JwtService}.
     */
    public JwtService(AuthProperties authProperties, ObjectProvider<JwtClaimsCustomizer> claimsCustomizers) {
        this(authProperties, () -> claimsCustomizers.orderedStream().toList());
    }

    private JwtService(AuthProperties authProperties, Supplier<List<JwtClaimsCustomizer>> claimsCustomizers) {
        this.signingKey = Keys.hmacShaKeyFor(JwtSecret.requireValid(authProperties.getJwt().getSecret()));
        this.accessTokenTtl = authProperties.getJwt().getAccessTokenTtl();
        this.claimsCustomizers = claimsCustomizers;
    }

    private static Supplier<List<JwtClaimsCustomizer>> constant(List<JwtClaimsCustomizer> customizers) {
        return () -> customizers;
    }

    /**
     * Émet un access token. Point de passage unique de toutes les émissions (login, refresh, OAuth2).
     *
     * @throws AccessTokenIssuanceException si un {@link JwtClaimsCustomizer} lève une exception, modifie ou retire
     *                                      un claim réservé, ou si les claims ne sont pas sérialisables
     */
    public String generateToken(AuthUser user) {
        long now = System.currentTimeMillis();
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", user.getUsername());
        claims.put("iss", ISSUER);
        claims.put("iat", new Date(now));
        claims.put("exp", new Date(now + accessTokenTtl.toMillis()));
        claims.put("roles", new LinkedHashSet<>(user.getRoles()));

        List<JwtClaimsCustomizer> customizers;
        try {
            customizers = claimsCustomizers.get();
        } catch (RuntimeException e) {
            throw new AccessTokenIssuanceException("Unable to resolve the JwtClaimsCustomizer beans", e);
        }
        if (!customizers.isEmpty()) {
            Map<String, Object> reserved = snapshotReserved(claims);
            for (JwtClaimsCustomizer customizer : customizers) {
                try {
                    customizer.customize(user, claims);
                } catch (RuntimeException e) {
                    throw new AccessTokenIssuanceException("JwtClaimsCustomizer " + customizer.getClass().getName()
                            + " failed: " + e.getMessage(), e);
                }
                checkReservedUntouched(customizer, reserved, claims);
            }
        }

        try {
            return Jwts
                    .builder()
                    .claims(claims)
                    .signWith(signingKey)
                    .compact();
        } catch (RuntimeException e) {
            throw new AccessTokenIssuanceException("Unable to build the access token (are all claims "
                    + "JSON-serializable?): " + e.getMessage(), e);
        }
    }

    private static Map<String, Object> snapshotReserved(Map<String, Object> claims) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        for (String name : RESERVED_CLAIMS) {
            Object value = claims.get(name);
            if (value instanceof Date date) {
                value = new Date(date.getTime());
            } else if (value instanceof Set<?> set) {
                value = Set.copyOf(set);
            }
            snapshot.put(name, value);
        }
        return snapshot;
    }

    private static void checkReservedUntouched(JwtClaimsCustomizer customizer, Map<String, Object> reserved,
                                               Map<String, Object> claims) {
        for (Map.Entry<String, Object> entry : reserved.entrySet()) {
            String name = entry.getKey();
            if (!claims.containsKey(name) || !Objects.equals(entry.getValue(), claims.get(name))) {
                throw new AccessTokenIssuanceException("JwtClaimsCustomizer " + customizer.getClass().getName()
                        + " must not override or remove the reserved claim '" + name + "' (reserved claims: "
                        + String.join(", ", RESERVED_CLAIMS) + ")");
            }
        }
    }

    /**
     * Durée de validité des access tokens émis.
     */
    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    public String extractUserName(String token) {
        return extractClaims(token, Claims::getSubject);
    }

    private <T> T extractClaims(String token, Function<Claims,T> claimResolver) {
        Claims claims = extractClaims(token);
        return claimResolver.apply(claims);
    }

    private Claims extractClaims(String token) {
        return Jwts
                .parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        final String userName = extractUserName(token);
        return (userName.equals(userDetails.getUsername()) && !isTokenExpired(token));
    }



    private boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    private Date extractExpiration(String token) {
        return extractClaims(token, Claims::getExpiration);
    }
}