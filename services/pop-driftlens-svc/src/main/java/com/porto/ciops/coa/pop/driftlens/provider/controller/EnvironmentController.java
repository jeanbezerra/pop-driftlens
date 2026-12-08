package com.porto.ciops.coa.pop.driftlens.provider.controller;

import com.porto.ciops.coa.pop.driftlens.provider.dto.CreateEnvironmentRequest;
import com.porto.ciops.coa.pop.driftlens.provider.service.EnvironmentService;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class EnvironmentController {
  private final CurrentAccessScope accessScope;

  private final EnvironmentService service;

  public EnvironmentController(EnvironmentService service, CurrentAccessScope accessScope) {
    this.accessScope = accessScope;
    this.service = service;
  }

  @PostMapping("/environments")
  @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  public Map<String, UUID> create(@Valid @RequestBody CreateEnvironmentRequest body) {
    return Map.of(
        "id",
        service.save(
            accessScope.forEnvironmentCreation(body.id()),
            body.id(),
            body.tenantName(),
            body.name(),
            body.baseUrl(),
            body.credentialId() != null ? "db:" + body.credentialId() : body.secretRef()));
  }

  @PutMapping("/environments/{id}/credential")
  public org.springframework.http.ResponseEntity<Void> credential(
      @PathVariable UUID id,
      @RequestBody com.porto.ciops.coa.pop.driftlens.provider.dto.CredentialSelection request) {
    service.bindCredential(accessScope.current(), id, request.credentialId());
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  @GetMapping("/environments")
  public List<Map<String, Object>> environments() {
    return service.environments(accessScope.current());
  }

  @GetMapping("/providers")
  public List<Map<String, Object>> providers() {
    return service.providers();
  }
}
