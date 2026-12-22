package com.example.user_service.service;

import com.example.user_service.model.User;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import javax.crypto.spec.SecretKeySpec;

/**
 * Creates the signed token (JWT, HS256) a user gets at login (FR-02). The API Gateway checks it with the same
 * secret, so no session is stored on the server.
 *
 * <p>Claims: {@code sub} = user id, {@code campusId}, {@code role}, and {@code restaurantId} for restaurant staff.
 */
@Component
public class TokenService {

    public static final String ISSUER = "campusdash";

    private final JwtEncoder encoder;
    private final Duration expiry;

    public TokenService(@Value("${campusdash.jwt.secret}") String secret,
                        @Value("${campusdash.jwt.expiry}") Duration expiry) {
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) {
            throw new IllegalArgumentException("campusdash.jwt.secret must be at least 32 characters");
        }
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(key, "HmacSHA256")));
        this.expiry = expiry;
    }

    public String issueToken(User user) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plus(expiry))
                .claim("campusId", user.getCampusId())
                .claim("role", user.getRole().name());
        if (user.getRestaurantId() != null) {
            claims.claim("restaurantId", user.getRestaurantId());
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    public long expiresInSeconds() {
        return expiry.toSeconds();
    }
}
