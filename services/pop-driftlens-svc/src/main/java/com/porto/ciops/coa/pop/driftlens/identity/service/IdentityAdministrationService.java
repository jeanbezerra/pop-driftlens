package com.porto.ciops.coa.pop.driftlens.identity.service;

import com.porto.ciops.coa.pop.driftlens.identity.dto.*;
import com.porto.ciops.coa.pop.driftlens.identity.repository.IdentityRepository;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.AdministrativeAuditService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
@ConditionalOnProperty(name="driftlens.auth.mode", havingValue="local", matchIfMissing=true)
public class IdentityAdministrationService {
    private final IdentityRepository repository;
    private final LocalIdentityService identities;
    private final PasswordEncoder passwords;
    private final AdministrativeAuditService audit;

    public IdentityAdministrationService(IdentityRepository repository, LocalIdentityService identities,
            PasswordEncoder passwords, AdministrativeAuditService audit) {
        this.repository = repository;
        this.identities = identities;
        this.passwords = passwords;
        this.audit = audit;
    }

    @Transactional(readOnly=true)
    public UserResponse me(AccessScope scope) {
        return identities.response(repository.access(scope.tenantId(), UUID.fromString(scope.subject())));
    }

    @Transactional(readOnly=true)
    public List<UserResponse> users(AccessScope scope) {
        return repository.userIds(scope.tenantId()).stream()
                .map(id -> identities.response(repository.access(scope.tenantId(), id))).toList();
    }

    public List<Map<String,Object>> roles() { return repository.rolePermissions(); }

    @Transactional
    public UserResponse create(AccessScope scope, CreateUserRequest request) {
        LocalAuthenticationService.validatePassword(request.password());
        requireGrants(scope, request.roles(), request.environments());
        repository.lockTenant(scope.tenantId());
        UUID id = repository.createUser(scope.tenantId(), LocalAuthenticationService.normalizeUsername(request.username()),
                passwords.encode(request.password()));
        repository.replaceGrants(scope.tenantId(), id, request.roles(), request.environments());
        audit.record(scope, "CREATE_USER", id);
        return identities.response(repository.access(scope.tenantId(), id));
    }

    @Transactional
    public UserResponse update(AccessScope scope, UUID id, UpdateUserRequest request) {
        repository.lockTenant(scope.tenantId());
        var current = repository.access(scope.tenantId(), id);
        requireGrants(scope, request.roles(), request.environments());
        if (current.user().enabled() && current.roles().contains("ADMIN")
                && (!request.enabled() || !request.roles().contains("ADMIN"))
                && repository.otherEnabledAdmins(scope.tenantId(), id) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The last enabled administrator must be preserved");
        }
        repository.updateEnabled(scope.tenantId(), id, request.enabled());
        repository.replaceGrants(scope.tenantId(), id, request.roles(), request.environments());
        audit.record(scope, "UPDATE_USER_ACCESS", id);
        return identities.response(repository.access(scope.tenantId(), id));
    }

    @Transactional
    public void logout(AccessScope scope) {
        UUID id = UUID.fromString(scope.subject());
        repository.revokeTokens(scope.tenantId(), id);
        audit.record(scope, "REVOKE_USER_TOKENS", id);
    }

    @Transactional
    public void changePassword(AccessScope scope, ChangePasswordRequest request) {
        LocalAuthenticationService.validatePassword(request.newPassword());
        UUID id = UUID.fromString(scope.subject());
        var user = repository.find(scope.tenantId(), id);
        if (request.currentPassword() == null
                || request.currentPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72
                || !passwords.matches(request.currentPassword(), user.passwordHash())) {
            throw new BadCredentialsException("Invalid credentials");
        }
        repository.changePassword(scope.tenantId(), id, passwords.encode(request.newPassword()));
        audit.record(scope, "CHANGE_PASSWORD", id);
    }

    private void requireGrants(AccessScope scope, Set<String> roles, Set<UUID> environments) {
        if (!repository.validGrants(scope.tenantId(), roles, environments)) {
            throw new IllegalArgumentException("Invalid role or environment assignment");
        }
    }
}
