package com.porto.ciops.coa.pop.driftlens.assessment.controller;

import com.porto.ciops.coa.pop.driftlens.assessment.dto.AssessmentRuleRequest;
import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentQueryService;
import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentReprocessingService;
import com.porto.ciops.coa.pop.driftlens.assessment.service.AssessmentRuleService;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class AssessmentController {
    private final CurrentAccessScope accessScope;

    private final AssessmentRuleService service;

    private final AssessmentQueryService queries;
    private final AssessmentReprocessingService reprocessing;

    public AssessmentController(
            AssessmentRuleService service,
            AssessmentQueryService queries,
            AssessmentReprocessingService reprocessing,
            CurrentAccessScope accessScope) {
        this.accessScope = accessScope;
        this.service = service;
        this.queries = queries;
        this.reprocessing = reprocessing;
    }

    @GetMapping("/assessment-rules")
    public Object rules(
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.rules(accessScope.current(), cursor, limit);
    }

    @PostMapping("/assessment-rules")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Object create(@Valid @RequestBody AssessmentRuleRequest rule) {
        return Map.of(
                "id",
                service.saveRule(accessScope.current(), null, rule.name(), rule.definition()));
    }

    @PutMapping("/assessment-rules/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Object update(@PathVariable UUID id, @Valid @RequestBody AssessmentRuleRequest rule) {
        return Map.of(
                "id", service.saveRule(accessScope.current(), id, rule.name(), rule.definition()));
    }

    @GetMapping("/assessment-rules/{id}/versions")
    public Object versions(
            @PathVariable UUID id,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.ruleVersions(accessScope.current(), id, cursor, limit);
    }

    @GetMapping("/assessments")
    public Object assessments(
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) String classification) {
        return queries.assessments(accessScope.current(), cursor, limit, classification);
    }

    @GetMapping("/regressions")
    public Object regressions(
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.assessments(accessScope.current(), cursor, limit, "REGRESSION");
    }

    @GetMapping("/improvements")
    public Object improvements(
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "100") int limit) {
        return queries.assessments(accessScope.current(), cursor, limit, "IMPROVEMENT");
    }

    @PostMapping("/assessments/reprocess")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> reprocess(
            @RequestParam(required = false) UUID after,
            @RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.accepted()
                .body(Map.of("runId", reprocessing.reprocess(accessScope.current(), after, limit)));
    }
}
