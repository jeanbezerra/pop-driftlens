package com.porto.ciops.coa.pop.driftlens.shared.security.service;

import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class CurrentAccessScope {
    public AccessScope forEnvironmentCreation(UUID environmentId) {
        var scope = current();
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("LOCAL_ENVIRONMENT_ADMIN"))) {
            var environments = new ArrayList<>(scope.environments());
            if (!environments.contains(environmentId)) environments.add(environmentId);
            return new AccessScope(scope.tenantId(), List.copyOf(environments), scope.subject());
        }
        return scope;
    }

    public AccessScope current() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt))
            throw new AccessDeniedException("JWT required");
        try {
            List<String> ids = jwt.getClaimAsStringList("environments");
            return new AccessScope(
                    UUID.fromString(jwt.getClaimAsString("tenant_id")),
                    ids == null ? List.of() : ids.stream().map(UUID::fromString).toList(),
                    jwt.getSubject());
        } catch (RuntimeException e) {
            throw new AccessDeniedException("Invalid tenant/environment claims");
        }
    }
}
