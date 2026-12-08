package com.porto.ciops.coa.pop.driftlens.kubernetes.controller;

import com.porto.ciops.coa.pop.driftlens.kubernetes.model.KubernetesScope;
import com.porto.ciops.coa.pop.driftlens.kubernetes.service.KubernetesAnalysisService;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/kubernetes")
public class KubernetesController {
  private final KubernetesAnalysisService service;
  private final CurrentAccessScope access;

  public KubernetesController(KubernetesAnalysisService service, CurrentAccessScope access) {
    this.service = service;
    this.access = access;
  }

  @GetMapping("/environments/{id}/capabilities")
  public Object capabilities(@PathVariable UUID id) {
    return service.capabilities(access.current(), id);
  }

  @PutMapping("/environments/{id}/connection")
  public ResponseEntity<Void> configure(
      @PathVariable UUID id,
      @RequestBody
          com.porto.ciops.coa.pop.driftlens.kubernetes.dto.PlatformConnectionRequest request) {
    service.configure(access.current(), id, request.platformUrl(), request.credentialId());
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/environments/{id}/discover")
  public Object discover(@PathVariable UUID id) {
    return service.discover(access.current(), id);
  }

  @PostMapping("/environments/{id}/namespaces")
  public Object namespaces(@PathVariable UUID id, @RequestParam String clusterUid) {
    return service.namespaces(access.current(), id, clusterUid);
  }

  @PostMapping("/analyses")
  public ResponseEntity<?> create(@RequestBody KubernetesScope scope) {
    UUID id = service.submit(access.current(), scope);
    return ResponseEntity.accepted()
        .location(
            ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/kubernetes/analyses/{id}")
                .buildAndExpand(id)
                .toUri())
        .body(Map.of("executionId", id));
  }

  @GetMapping("/analyses")
  public Object list(
      @RequestParam(required = false) UUID environment,
      @RequestParam(required = false) UUID cursor,
      @RequestParam(defaultValue = "25") int limit) {
    return service.analyses(access.current(), environment, cursor, limit);
  }

  @GetMapping("/analyses/{id}")
  public Object analysis(@PathVariable UUID id) {
    return service.analysis(access.current(), id);
  }

  @GetMapping("/analyses/{id}/health")
  public Object health(@PathVariable UUID id) {
    return service.part(access.current(), id, "health");
  }

  @GetMapping("/analyses/{id}/metrics")
  public Object metrics(@PathVariable UUID id) {
    return service.part(access.current(), id, "metrics");
  }

  @GetMapping("/analyses/{id}/inventory")
  public Object inventory(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "") String namespace,
      @RequestParam(defaultValue = "") String search,
      @RequestParam(defaultValue = "") String kind,
      @RequestParam(defaultValue = "") String resource,
      @RequestParam(defaultValue = "0") int cursor,
      @RequestParam(defaultValue = "25") int limit) {
    return service.entries(
        access.current(), id, "resources", namespace, search, kind, resource, cursor, limit);
  }

  @GetMapping("/analyses/{id}/events")
  public Object events(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "") String namespace,
      @RequestParam(defaultValue = "") String search,
      @RequestParam(defaultValue = "") String kind,
      @RequestParam(defaultValue = "") String resource,
      @RequestParam(defaultValue = "0") int cursor,
      @RequestParam(defaultValue = "25") int limit) {
    return service.entries(
        access.current(), id, "events", namespace, search, kind, resource, cursor, limit);
  }

  @PostMapping("/analyses/{id}/cancel")
  public ResponseEntity<Void> cancel(@PathVariable UUID id) {
    service.cancel(access.current(), id);
    return ResponseEntity.accepted().build();
  }
}
