package com.porto.ciops.coa.pop.driftlens.credential.controller;

import com.porto.ciops.coa.pop.driftlens.credential.dto.CredentialRequest;
import com.porto.ciops.coa.pop.driftlens.credential.service.CredentialService;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/credentials")
public class CredentialController {
  private final CredentialService service;
  private final CurrentAccessScope access;

  public CredentialController(CredentialService service, CurrentAccessScope access) {
    this.service = service;
    this.access = access;
  }

  @GetMapping
  public Object list(
      @RequestParam(defaultValue = "") String provider,
      @RequestParam(defaultValue = "") String kind,
      @RequestParam(defaultValue = "") String search,
      @RequestParam(required = false) UUID cursor,
      @RequestParam(defaultValue = "100") int limit) {
    return service.list(access.current(), provider, kind, search, cursor, limit);
  }

  @PostMapping
  public ResponseEntity<?> create(@RequestBody CredentialRequest request) {
    UUID id = service.save(access.current(), null, request);
    return ResponseEntity.created(
            ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(id)
                .toUri())
        .body(Map.of("id", id));
  }

  @PutMapping("/{id}")
  public Object update(@PathVariable UUID id, @RequestBody CredentialRequest request) {
    return Map.of("id", service.save(access.current(), id, request));
  }
}
