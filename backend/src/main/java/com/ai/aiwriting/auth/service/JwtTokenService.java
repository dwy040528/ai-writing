package com.ai.aiwriting.auth.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.user.pojo.po.User;
import com.ai.aiwriting.common.context.CurrentUser;
import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/**
 * 负责身份令牌生成、校验
 * */
@Service
public class JwtTokenService {
    private static final String USERNAME_CLAIM = "username";
    private static final String ROLE_CLAIM = "role";

    private final Algorithm algorithm;
    private final JWTVerifier verifier;
    private final long expirationMillis;

    public JwtTokenService(
            @Value("${security.jwt.secret}") String secret,
            @Value("${security.jwt.expiration-ms:86400000}") long expirationMillis) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("JWT secret must contain at least 32 UTF-8 bytes");
        }
        if (expirationMillis <= 0) {
            throw new IllegalArgumentException("JWT expiration must be greater than zero");
        }

        this.algorithm = Algorithm.HMAC256(secret);
        this.verifier = JWT.require(algorithm).build();
        this.expirationMillis = expirationMillis;
    }

    public String createToken(User user) {
        if (user == null || user.getId() == null || user.getId() <= 0
                || user.getUsername() == null || user.getUsername().isBlank() || user.getRole() == null) {
            throw new BizException(CommonErrorCode.INTERNAL_ERROR);
        }

        Instant issuedAt = Instant.now();
        return JWT.create()
                .withSubject(user.getId().toString())
                .withClaim(USERNAME_CLAIM, user.getUsername())
                .withClaim(ROLE_CLAIM, user.getRole().name())
                .withIssuedAt(Date.from(issuedAt))
                .withExpiresAt(Date.from(issuedAt.plusMillis(expirationMillis)))
                .sign(algorithm);
    }

    public CurrentUser verifyAndRead(String token) {
        if (token == null || token.isBlank()) {
            throw unauthorized();
        }

        try {
            DecodedJWT decodedJWT = verifier.verify(token);
            String subject = decodedJWT.getSubject();
            String username = decodedJWT.getClaim(USERNAME_CLAIM).asString();
            String role = decodedJWT.getClaim(ROLE_CLAIM).asString();
            if (subject == null || username == null || role == null || decodedJWT.getExpiresAt() == null) {
                throw unauthorized();
            }

            long userId = Long.parseLong(subject);
            if (userId <= 0) {
                throw unauthorized();
            }
            return new CurrentUser(userId, username, role);
        } catch (RuntimeException exception) {
            throw unauthorized();
        }
    }

    private static BizException unauthorized() {
        return new BizException(CommonErrorCode.UNAUTHORIZED);
    }
}
