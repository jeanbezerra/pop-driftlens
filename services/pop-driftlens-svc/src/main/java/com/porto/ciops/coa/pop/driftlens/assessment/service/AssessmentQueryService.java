package com.porto.ciops.coa.pop.driftlens.assessment.service;

import com.porto.ciops.coa.pop.driftlens.assessment.repository.AssessmentReadRepository;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.CursorPage;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.PageLimits;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class AssessmentQueryService {
    private final AssessmentReadRepository repository;

    public AssessmentQueryService(AssessmentReadRepository repository) {
        this.repository = repository;
    }

    public CursorPage assessments(
            AccessScope scope, UUID cursor, int limit, String classification) {
        PageLimits.validate(limit);
        return CursorPage.fromRows(
                repository.findAssessments(scope, cursor, limit, classification), limit);
    }

    public CursorPage rules(AccessScope scope, UUID cursor, int limit) {
        PageLimits.validate(limit);
        return CursorPage.fromRows(repository.findRules(scope, cursor, limit), limit);
    }

    public CursorPage ruleVersions(AccessScope scope, UUID rule, UUID cursor, int limit) {
        PageLimits.validate(limit);
        return CursorPage.fromRows(repository.findRuleVersions(scope, rule, cursor, limit), limit);
    }
}
