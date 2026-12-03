package com.porto.ciops.coa.pop.driftlens.assessment.service;

import com.porto.ciops.coa.pop.driftlens.assessment.model.AssessmentRuleSeed;
import com.porto.ciops.coa.pop.driftlens.assessment.model.AssessmentRuleTemplate;
import com.porto.ciops.coa.pop.driftlens.assessment.repository.AssessmentRuleRepository;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class AssessmentRuleInitializer {
    private final AssessmentRuleRepository repository;

    public AssessmentRuleInitializer(AssessmentRuleRepository repository) {
        this.repository = repository;
    }

    public void initialize(UUID tenant) {
        var templates =
                List.of(
                        new AssessmentRuleTemplate(
                                "ownership-added",
                                "/relationships/OWNERSHIP",
                                "ADDED",
                                "IMPROVEMENT",
                                "LOW"),
                        new AssessmentRuleTemplate(
                                "ownership-removed",
                                "/relationships/OWNERSHIP",
                                "REMOVED",
                                "REGRESSION",
                                "HIGH"),
                        new AssessmentRuleTemplate(
                                "tags-added", "/relationships/TAG", "ADDED", "IMPROVEMENT", "LOW"),
                        new AssessmentRuleTemplate(
                                "tags-removed",
                                "/relationships/TAG",
                                "REMOVED",
                                "REGRESSION",
                                "MEDIUM"));
        var rules =
                templates.stream()
                        .map(
                                template ->
                                        new AssessmentRuleSeed(
                                                UUID.nameUUIDFromBytes(
                                                        (tenant + ":" + template.name())
                                                                .getBytes(StandardCharsets.UTF_8)),
                                                tenant,
                                                template.name(),
                                                Json.MAPPER.valueToTree(
                                                        Map.of(
                                                                "path",
                                                                template.path(),
                                                                "operator",
                                                                template.operator(),
                                                                "classification",
                                                                template.classification(),
                                                                "criticality",
                                                                template.criticality()))))
                        .toList();
        repository.insertDefaults(rules);
    }
}
