package com.porto.ciops.coa.pop.driftlens.indicator.controller;

import com.porto.ciops.coa.pop.driftlens.indicator.service.IndicatorQueryService;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;

import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class IndicatorController {
    private final CurrentAccessScope accessScope;

    private final IndicatorQueryService service;

    public IndicatorController(IndicatorQueryService service, CurrentAccessScope accessScope) {
        this.accessScope = accessScope;
        this.service = service;
    }

    @GetMapping("/indicators")
    public Object indicators() {
        return service.definitions();
    }

    @GetMapping("/indicators/{id}/history")
    public Object history(
            @PathVariable String id,
            @RequestParam(required = false) UUID environment,
            @RequestParam Instant from,
            @RequestParam Instant to,
            @RequestParam(defaultValue = "100") int limit) {
        return service.history(accessScope.current(), id, environment, from, to, limit);
    }

    @GetMapping("/scorecards")
    public Object scorecards(@RequestParam(required = false) Instant at) {
        return service.scorecards(accessScope.current(), at == null ? Instant.now() : at);
    }
}
