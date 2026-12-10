package com.enokdev.spring_boot_starter_auth.services;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import com.enokdev.spring_boot_starter_auth.config.AuthProperties;
import com.enokdev.spring_boot_starter_auth.config.JwtSecret;
import org.springframework.security.core.userdetails.UserDetails;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public class JwtService {

    private final SecretKey signingKey;
    private final Duration accessTokenTtl;

    public JwtService(AuthProperties authProperties) {
        this.signingKey = Keys.hmacShaKeyFor(JwtSecret.requireValid(authProperties.getJwt().getSecret()));
        this.accessTokenTtl = authProperties.getJwt().getAccessTokenTtl();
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
                .expiration(new Date(now + accessTokenTtl.toMillis()))
                .and()
                .signWith(signingKey)
                .compact();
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