package com.porto.ciops.coa.pop.driftlens.assessment.service;

import com.porto.ciops.coa.pop.driftlens.assessment.model.AssessmentOutcome;
import com.porto.ciops.coa.pop.driftlens.assessment.repository.AssessmentResultRepository;
import com.porto.ciops.coa.pop.driftlens.assessment.repository.AssessmentRuleRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AssessmentEvaluationService {
    private final AssessmentRuleRepository rules;
    private final AssessmentResultRepository results;

    public AssessmentEvaluationService(
            AssessmentRuleRepository rules, AssessmentResultRepository results) {
        this.rules = rules;
        this.results = results;
    }

    @Transactional
    public void evaluateChange(UUID tenant, UUID change, UUID run) {
        var context = results.findChange(tenant, change);
        boolean matched = false;
        if (!context.technical() && !context.operation().equals("MISSING"))
            for (var rule : rules.findCurrent(tenant)) {
                var definition = rule.definition();
                if (definition.has("environmentId")
                        && !context.environment()
                                .toString()
                                .equals(definition.path("environmentId").asText())) continue;
                var result =
                        AssessmentEngine.evaluate(
                                definition,
                                context.before(),
                                context.after(),
                                context.domain(),
                                false,
                                context.operation());
                if (result != null) {
                    results.insert(tenant, change, rule.id(), run, result);
                    matched = true;
                }
            }
        if (!matched)
            results.insert(
                    tenant,
                    change,
                    null,
                    run,
                    new AssessmentOutcome(
                            context.technical() || context.operation().equals("MISSING")
                                    ? "UNKNOWN"
                                    : "NEUTRAL",
                            "INFORMATIONAL",
                            "No applicable semantic rule"));
    }
}
