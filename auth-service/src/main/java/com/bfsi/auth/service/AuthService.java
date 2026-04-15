package com.bfsi.auth.service;

import com.bfsi.auth.model.AuthRequest;
import com.bfsi.auth.model.AuthResponse;
import com.bfsi.auth.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * In production: users are fetched from a database.
 * This demo uses an in-memory user store for portability.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final JwtUtil       jwtUtil;
    private final PasswordEncoder encoder;

    // In-memory user store: username -> {password_hash, role}
    private static final Map<String, UserRecord> USERS = Map.of(
        "alice",  new UserRecord("$2a$12$7QVGajF5yH1uYLBaRmj7Aeg1lcFQmqKWy2NxuPHTnnF4lmaTDCKBm", "USER"),  // password: alice123
        "bob",    new UserRecord("$2a$12$7QVGajF5yH1uYLBaRmj7Aeg1lcFQmqKWy2NxuPHTnnF4lmaTDCKBm", "USER"),  // password: alice123
        "admin",  new UserRecord("$2a$12$DZX6Pw5d7/V5MXf5EBnPJOwDSb3KrWd5LBHPyV.9l8V/nT4bSH96y", "ADMIN") // password: admin123
    );

    public AuthResponse login(AuthRequest request) {
        String username = request.getUsername().toLowerCase().trim();
        UserRecord user = USERS.get(username);

        if (user == null || !encoder.matches(request.getPassword(), user.passwordHash())) {
            log.warn("[AUTH] Failed login attempt for username={}", username);
            throw new IllegalArgumentException("Invalid credentials");
        }

        String token = jwtUtil.generateToken(username, user.role());
        log.info("[AUTH] Token issued for username={}, role={}", username, user.role());

        return AuthResponse.builder()
            .accessToken(token)
            .tokenType("Bearer")
            .expiresIn(3600)
            .username(username)
            .role(user.role())
            .build();
    }

    public boolean validateToken(String token) {
        return jwtUtil.isValid(token);
    }

    record UserRecord(String passwordHash, String role) {}
}
