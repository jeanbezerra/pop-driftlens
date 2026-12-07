package com.porto.ciops.coa.pop.driftlens.identity.service;

import com.porto.ciops.coa.pop.driftlens.identity.configuration.LocalKeyMaterial;
import com.porto.ciops.coa.pop.driftlens.identity.dto.*;
import com.porto.ciops.coa.pop.driftlens.identity.repository.IdentityRepository;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import io.github.resilience4j.ratelimiter.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@Service
@ConditionalOnProperty(name="driftlens.auth.mode", havingValue="local", matchIfMissing=true)
public class LocalAuthenticationService {
    private final IdentityRepository repository;
    private final PasswordEncoder passwords;
    private final LocalKeyMaterial keys;
    private final LocalTokenService tokens;
    private final AdministrativeAuditService audit;
    private final String dummyHash;
    private final RateLimiter limiter = RateLimiter.of("local-login", RateLimiterConfig.custom()
            .limitForPeriod(30).limitRefreshPeriod(Duration.ofMinutes(1)).timeoutDuration(Duration.ZERO).build());

    public LocalAuthenticationService(IdentityRepository repository, PasswordEncoder passwords,
            LocalKeyMaterial keys, LocalTokenService tokens, AdministrativeAuditService audit) {
        this.repository = repository;
        this.passwords = passwords;
        this.keys = keys;
        this.tokens = tokens;
        this.audit = audit;
        dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public TokenResponse setup(SetupRequest request) {
        throttle();
        if (!keys.matchesSetupToken(request.setupToken())) throw new BadCredentialsException("Invalid credentials");
        validatePassword(request.password());
        String username = normalizeUsername(request.username());
        repository.lockSetup();
        if (repository.hasUsers()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Initial setup already completed");
        UUID tenant = UUID.randomUUID();
        repository.createTenant(tenant, request.tenantName());
        UUID id = repository.createUser(tenant, username, passwords.encode(request.password()));
        repository.replaceGrants(tenant, id, Set.of("ADMIN"), Set.of());
        audit.record(new AccessScope(tenant, List.of(), id.toString()), "SETUP_ADMIN", id);
        return tokens.issue(repository.access(tenant, id));
    }

    @Transactional(noRollbackFor=BadCredentialsException.class)
    public TokenResponse login(LoginRequest request) {
        throttle();
        if (request.password() == null || request.password().isBlank()) {
            throw new BadCredentialsException("Invalid credentials");
        }
        var candidate = repository.findForLogin(request.tenantId(), request.username().strip().toLowerCase(Locale.ROOT));
        boolean valid = request.password().getBytes(StandardCharsets.UTF_8).length <= 72
                && passwords.matches(request.password(), candidate.map(u -> u.passwordHash()).orElse(dummyHash));
        if (candidate.isEmpty()) throw new BadCredentialsException("Invalid credentials");
        var user = candidate.get();
        if (!user.enabled() || (user.lockedUntil() != null && user.lockedUntil().isAfter(Instant.now()))) {
            throw new BadCredentialsException("Invalid credentials");
        }
        if (!valid) {
            repository.failedLogin(user.tenantId(), user.id());
            throw new BadCredentialsException("Invalid credentials");
        }
        repository.successfulLogin(user.tenantId(), user.id());
        return tokens.issue(repository.access(user.tenantId(), user.id()));
    }

    public static String normalizeUsername(String username) {
        String normalized = username.strip().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9][a-z0-9._@-]{2,99}")) throw new IllegalArgumentException("Invalid username");
        return normalized;
    }

    public static void validatePassword(String password) {
        if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password must have at least 12 characters and at most 72 UTF-8 bytes");
        }
    }

    private void throttle() {
        if (!limiter.acquirePermission()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Login limit exceeded");
    }
}
