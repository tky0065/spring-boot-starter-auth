package com.enokdev.spring_boot_starter_auth.services;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import com.enokdev.spring_boot_starter_auth.config.AuthProperties;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Service
public class JwtService {

    static final String SECRET_PROPERTY = "spring-boot-starter-auth.jwt.secret";
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey signingKey;
    private final long jwtExpiration;

    public JwtService(AuthProperties authProperties) {
        this.signingKey = signingKey(authProperties.getJwt().getSecret());
        this.jwtExpiration = authProperties.getJwt().getExpiration();
    }

    private static SecretKey signingKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(SECRET_PROPERTY + " must be set (at least 256 bits / 32 bytes)");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(SECRET_PROPERTY + " must be at least 256 bits (32 bytes), got "
                    + bytes.length * 8 + " bits");
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    public String generateToken(AuthUser user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("roles", user.getRoles());
        long now = System.currentTimeMillis();
        return Jwts
                .builder()
                .claims()
                .add(claims)
                .subject(user.getUsername())
                .issuer("DCB")
                .issuedAt(new Date(now))
                .expiration(new Date(now + jwtExpiration))
                .and()
                .signWith(signingKey)
                .compact();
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