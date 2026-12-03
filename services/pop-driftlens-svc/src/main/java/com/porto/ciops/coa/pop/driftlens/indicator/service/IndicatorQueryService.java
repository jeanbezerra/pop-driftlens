package com.porto.ciops.coa.pop.driftlens.indicator.service;

import com.porto.ciops.coa.pop.driftlens.indicator.repository.IndicatorRepository;
import com.porto.ciops.coa.pop.driftlens.shared.pagination.PageLimits;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.AccessScope;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

@Service
public class IndicatorQueryService {
    private final IndicatorRepository repository;

    public IndicatorQueryService(IndicatorRepository repository) {
        this.repository = repository;
    }

    public List<Map<String, Object>> definitions() {
        return repository.definitions();
    }

    public List<Map<String, Object>> history(
            AccessScope scope,
            String indicator,
            UUID environment,
            Instant from,
            Instant to,
            int limit) {
        PageLimits.validate(limit);
        if (environment != null) scope.requireEnvironment(environment);
        return repository.history(scope, indicator, environment, from, to, limit);
    }

    public List<Map<String, Object>> scorecards(AccessScope scope, Instant at) {
        return repository.scorecards(scope, at);
    }
}
