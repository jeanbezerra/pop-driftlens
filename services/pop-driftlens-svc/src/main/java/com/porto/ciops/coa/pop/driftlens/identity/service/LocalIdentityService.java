package com.porto.ciops.coa.pop.driftlens.identity.service;

import com.porto.ciops.coa.pop.driftlens.identity.dto.UserResponse;
import com.porto.ciops.coa.pop.driftlens.identity.model.IdentityAccess;
import com.porto.ciops.coa.pop.driftlens.identity.repository.IdentityRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import java.util.*;

@Service
@ConditionalOnProperty(name="driftlens.auth.mode", havingValue="local", matchIfMissing=true)
public class LocalIdentityService {
    private final IdentityRepository repository;

    public LocalIdentityService(IdentityRepository repository) { this.repository = repository; }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public JwtAuthenticationToken authenticate(Jwt token) {
        try {
            UUID tenant = UUID.fromString(token.getClaimAsString("tenant_id"));
            UUID id = UUID.fromString(token.getSubject());
            Number version = token.getClaim("token_version");
            var access = repository.access(tenant, id);
            if (!access.user().enabled() || version == null
                    || version.longValue() != access.user().tokenVersion()) {
                throw new InvalidBearerTokenException("Invalid or revoked token");
            }
            var authorities = new ArrayList<SimpleGrantedAuthority>();
            access.roles().forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
            access.permissions().forEach(p -> authorities.add(new SimpleGrantedAuthority("PERM_" + p)));
            if (access.roles().contains("ADMIN")) {
                authorities.add(new SimpleGrantedAuthority("LOCAL_ENVIRONMENT_ADMIN"));
            }
            var enriched = Jwt.withTokenValue(token.getTokenValue())
                    .headers(headers -> headers.putAll(token.getHeaders()))
                    .claims(claims -> claims.putAll(token.getClaims()))
                    .claim("roles", access.roles())
                    .claim("environments", access.environments().stream().map(UUID::toString).toList())
                    .build();
            return new JwtAuthenticationToken(enriched, authorities, id.toString());
        } catch (IllegalArgumentException | ClassCastException | EmptyResultDataAccessException failure) {
            throw new InvalidBearerTokenException("Invalid or revoked token");
        }
    }

    public UserResponse response(IdentityAccess access) {
        var u = access.user();
        return new UserResponse(u.id(), u.tenantId(), u.username(), u.enabled(),
                access.roles(), access.permissions(), access.environments());
    }
}
