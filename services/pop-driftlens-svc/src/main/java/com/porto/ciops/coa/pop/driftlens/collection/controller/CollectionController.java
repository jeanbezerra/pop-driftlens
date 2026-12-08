package com.porto.ciops.coa.pop.driftlens.collection.controller;

import com.porto.ciops.coa.pop.driftlens.collection.dto.CollectionDefinitionRequest;
import com.porto.ciops.coa.pop.driftlens.collection.dto.SyncRequest;
import com.porto.ciops.coa.pop.driftlens.collection.model.CollectionFilter;
import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionQueryService;
import com.porto.ciops.coa.pop.driftlens.collection.service.CollectionService;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.CursorPage;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.*;

@RestController
@RequestMapping("/api/v1/collections")
public class CollectionController {
    private final CurrentAccessScope accessScope;

    private final CollectionService service;
    private final CollectionQueryService queries;

    public CollectionController(
            CollectionService service,
            CollectionQueryService queries,
            CurrentAccessScope accessScope) {
        this.accessScope = accessScope;
        this.service = service;
        this.queries = queries;
    }

    @PostMapping
    public ResponseEntity<?> create(@Valid @RequestBody CollectionDefinitionRequest d) {
        UUID id =
                service.save(
                        accessScope.current(),
                        null,
                        d.environmentId(),
                        d.domain(),
                        d.config(),
                        d.intervalSeconds(),
                        d.enabled());
        return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentContextPath()
                        .path("/api/v1/collections/{id}").buildAndExpand(id).toUri())
                .body(Map.of("id", id));
    }

    @PutMapping("/{id}")
    public Map<String, UUID> update(
            @PathVariable UUID id, @Valid @RequestBody CollectionDefinitionRequest d) {
        return Map.of(
                "id",
                service.save(
                        accessScope.current(),
                        id,
                        d.environmentId(),
                        d.domain(),
                        d.config(),
                        d.intervalSeconds(),
                        d.enabled()));
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable UUID id) {
        return service.get(accessScope.current(), id);
    }

    @PostMapping("/{id}/sync")
    public ResponseEntity<?> sync(
            @PathVariable UUID id, @RequestBody(required = false) SyncRequest request) {
        return accepted(
                service.enqueue(
                        accessScope.current(),
                        id,
                        request == null ? "FULL_SYNC" : request.mode(),
                        null));
    }

    @GetMapping("/executions/{id}")
    public Map<String, Object> execution(@PathVariable UUID id) {
        return service.execution(accessScope.current(), id);
    }

    @PostMapping("/executions/{id}/retry")
    public ResponseEntity<?> retry(@PathVariable UUID id) {
        return accepted(service.retry(accessScope.current(), id));
    }

    @PostMapping("/executions/{id}/cancel")
    public ResponseEntity<Void> cancel(@PathVariable UUID id) {
        service.cancel(accessScope.current(), id);
        return ResponseEntity.accepted().build();
    }

    private ResponseEntity<?> accepted(UUID id) {
        return ResponseEntity.accepted()
                .location(ServletUriComponentsBuilder.fromCurrentContextPath()
                        .path("/api/v1/collections/executions/{id}").buildAndExpand(id).toUri())
                .body(Map.of("executionId", id));
    }

    @GetMapping
    public CursorPage list(
            @ModelAttribute CollectionFilter filter,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.collections(accessScope.current(), filter, cursor, limit);
    }

    @GetMapping("/executions")
    public CursorPage executions(
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.executions(accessScope.current(), cursor, limit);
    }
}
