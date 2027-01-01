package com.healthcare.config;

import com.healthcare.entity.UserAccount;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
    private final SecretKey key;

    public TokenService(@Value("${app.jwt-secret}") String secret) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
    }

    public String issue(UserAccount user) {
        return issue(user, null);
    }

    public String issue(UserAccount user, String sessionId) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject(user.getId().toString())
                .claim("ver", user.getTokenVersion())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(900)));
        if (sessionId != null) {
            builder.claim("sid", sessionId);
        }
        return builder.signWith(key).compact();
    }

    public TokenClaims claims(String token) {
        var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        Long version = claims.get("ver", Long.class);
        if (version == null) throw new IllegalArgumentException("Token version is missing");
        return new TokenClaims(Long.parseLong(claims.getSubject()), version, claims.get("sid", String.class));
    }

    public record TokenClaims(long userId, long version, String sessionId) { }
}
