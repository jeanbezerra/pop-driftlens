package com.porto.ciops.coa.pop.driftlens.identity.controller;

import com.porto.ciops.coa.pop.driftlens.identity.dto.*;
import com.porto.ciops.coa.pop.driftlens.identity.service.*;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/auth")
@ConditionalOnProperty(name="driftlens.auth.mode", havingValue="local", matchIfMissing=true)
public class IdentityController {
    private final LocalAuthenticationService authentication;
    private final IdentityAdministrationService administration;
    private final CurrentAccessScope scopes;

    public IdentityController(LocalAuthenticationService authentication,
            IdentityAdministrationService administration, CurrentAccessScope scopes) {
        this.authentication = authentication;
        this.administration = administration;
        this.scopes = scopes;
    }

    @PostMapping("/setup")
    public ResponseEntity<TokenResponse> setup(@Valid @RequestBody SetupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(authentication.setup(request));
    }

    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(authentication.login(request));
    }

    @GetMapping("/me")
    public UserResponse me() { return administration.me(scopes.current()); }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout() { administration.logout(scopes.current()); }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void password(@Valid @RequestBody ChangePasswordRequest request) {
        administration.changePassword(scopes.current(), request);
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('PERM_SECURITY_MANAGE')")
    public List<UserResponse> users() { return administration.users(scopes.current()); }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_SECURITY_MANAGE')")
    public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
        return administration.create(scopes.current(), request);
    }

    @PutMapping("/users/{id}")
    @PreAuthorize("hasAuthority('PERM_SECURITY_MANAGE')")
    public UserResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
        return administration.update(scopes.current(), id, request);
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('PERM_SECURITY_MANAGE')")
    public List<Map<String,Object>> roles() { return administration.roles(); }
}
