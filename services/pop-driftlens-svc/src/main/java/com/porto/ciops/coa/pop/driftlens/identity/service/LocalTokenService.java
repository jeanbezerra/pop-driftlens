package com.porto.ciops.coa.pop.driftlens.identity.service;

import com.porto.ciops.coa.pop.driftlens.identity.dto.TokenResponse;
import com.porto.ciops.coa.pop.driftlens.identity.model.IdentityAccess;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@ConditionalOnProperty(name="driftlens.auth.mode", havingValue="local", matchIfMissing=true)
public class LocalTokenService {
    private final JwtEncoder encoder;
    private final String issuer;
    private final String audience;
    private final long ttl;

    public LocalTokenService(JwtEncoder encoder,
            @Value("${driftlens.auth.issuer:urn:driftlens}") String issuer,
            @Value("${JWT_AUDIENCE:driftlens}") String audience,
            @Value("${driftlens.auth.token-ttl-seconds:900}") long ttl) {
        if (issuer.isBlank() || audience.isBlank() || ttl < 30 || ttl > 3600) {
            throw new IllegalArgumentException("Invalid local token configuration");
        }
        this.encoder = encoder;
        this.issuer = issuer;
        this.audience = audience;
        this.ttl = ttl;
    }

    public TokenResponse issue(IdentityAccess access) {
        Instant now = Instant.now();
        var user = access.user();
        var claims = JwtClaimsSet.builder().issuer(issuer).subject(user.id().toString())
                .audience(List.of(audience)).issuedAt(now).expiresAt(now.plusSeconds(ttl))
                .id(UUID.randomUUID().toString()).claim("tenant_id", user.tenantId().toString())
                .claim("token_version", user.tokenVersion()).claim("roles", access.roles()).build();
        var jwt = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(), claims));
        return new TokenResponse(jwt.getTokenValue(), "Bearer", ttl, user.tenantId());
    }
}
