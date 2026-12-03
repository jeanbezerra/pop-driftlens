package com.porto.ciops.coa.pop.driftlens.inventory.controller;

import com.porto.ciops.coa.pop.driftlens.inventory.model.InventoryFilter;
import com.porto.ciops.coa.pop.driftlens.inventory.service.InventoryQueryService;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.CursorPage;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;

import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class InventoryController {
    private final CurrentAccessScope accessScope;

    private final InventoryQueryService queries;

    public InventoryController(InventoryQueryService queries, CurrentAccessScope accessScope) {
        this.accessScope = accessScope;
        this.queries = queries;
    }

    @GetMapping("/entities")
    public CursorPage entities(
            @ModelAttribute InventoryFilter filter,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) Instant at) {
        return queries.entities(accessScope.current(), filter, cursor, limit, at);
    }

    @GetMapping("/entities/{id}")
    public Map<String, Object> entity(@PathVariable UUID id) {
        return queries.entity(accessScope.current(), id);
    }

    @GetMapping("/entities/{id}/versions")
    public List<Map<String, Object>> versions(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int afterVersion,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.versions(accessScope.current(), id, afterVersion, limit);
    }

    @GetMapping("/entities/{id}/versions/{version}")
    public Map<String, Object> version(@PathVariable UUID id, @PathVariable int version) {
        return queries.version(accessScope.current(), id, version);
    }

    @GetMapping("/entities/{id}/state")
    public Map<String, Object> state(@PathVariable UUID id, @RequestParam Instant at) {
        return queries.state(accessScope.current(), id, at);
    }

    @GetMapping("/entities/{id}/relationships")
    public CursorPage relationships(
            @PathVariable UUID id,
            @RequestParam(required = false) Instant at,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.relationships(accessScope.current(), id, at, cursor, limit);
    }

    @GetMapping("/entities/{id}/compare")
    public Map<String, Object> compare(
            @PathVariable UUID id,
            @RequestParam(required = false) Integer fromVersion,
            @RequestParam(required = false) Integer toVersion,
            @RequestParam(required = false) Instant fromDate,
            @RequestParam(required = false) Instant toDate) {
        return queries.compare(accessScope.current(), id, fromVersion, toVersion, fromDate, toDate);
    }

    @GetMapping({"/entities/{id}/timeline", "/entities/{id}/changes"})
    public CursorPage timeline(
            @PathVariable UUID id,
            @ModelAttribute InventoryFilter filter,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.changes(accessScope.current(), id, filter, cursor, limit);
    }

    @GetMapping("/changes")
    public CursorPage changes(
            @ModelAttribute InventoryFilter filter,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.changes(accessScope.current(), null, filter, cursor, limit);
    }

    @GetMapping("/changes/{id}")
    public Map<String, Object> change(@PathVariable UUID id) {
        return queries.change(accessScope.current(), id);
    }

    @GetMapping("/domains")
    public DomainType[] domains() {
        return DomainType.values();
    }

    @GetMapping("/domains/{domain}/entities")
    public CursorPage domainEntities(
            @PathVariable DomainType domain,
            @ModelAttribute InventoryFilter f,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) Instant at) {
        return queries.entities(
                accessScope.current(),
                new InventoryFilter(
                        f.environment(),
                        f.provider(),
                        domain,
                        f.externalId(),
                        f.from(),
                        f.to(),
                        f.operation(),
                        f.criticality(),
                        f.ownership(),
                        f.tag()),
                cursor,
                limit,
                at);
    }

    @GetMapping("/domains/{domain}/compare")
    public CursorPage domainCompare(
            @PathVariable DomainType domain,
            @RequestParam Instant from,
            @RequestParam Instant to,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.domainCompare(accessScope.current(), domain, from, to, cursor, limit);
    }
}
