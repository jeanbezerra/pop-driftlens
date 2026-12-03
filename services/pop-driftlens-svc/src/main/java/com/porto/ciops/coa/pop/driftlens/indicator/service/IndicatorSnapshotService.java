package com.porto.ciops.coa.pop.driftlens.indicator.service;

import com.porto.ciops.coa.pop.driftlens.indicator.model.IndicatorSnapshot;
import com.porto.ciops.coa.pop.driftlens.indicator.repository.IndicatorRepository;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.model.ObservationScope;

import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class IndicatorSnapshotService {

    private final IndicatorRepository repository;

    public IndicatorSnapshotService(IndicatorRepository repository) {
        this.repository = repository;
    }

    public void capture(ObservationScope s) {
        // A temporal join and EXISTS avoid multiplying denominators by tag/ownership relationships.
        var counts = repository.countCoverage(s);
        long total = counts.total(), uncertain = counts.uncertain();
        for (String id : List.of("known_entities", "tag_coverage", "ownership_coverage")) {
            long numerator =
                    id.equals("known_entities")
                            ? total
                            : (id.equals("tag_coverage") ? counts.tagged() : counts.owned());
            boolean inventory = java.util.Set.of("HOST", "SERVICE").contains(s.domain().name());
            boolean ownershipKnown = repository.isOwnershipCollected(s);
            String quality = uncertain > 0 ? "PARTIAL" : "OBSERVED_SCOPE_ONLY";
            if (!inventory && !id.equals("known_entities")) quality = "NOT_APPLICABLE";
            if (id.equals("ownership_coverage") && inventory && !ownershipKnown)
                quality = "UNAVAILABLE";
            Double value =
                    uncertain > 0
                                    || quality.equals("UNAVAILABLE")
                                    || quality.equals("NOT_APPLICABLE")
                                    || total == 0 && !id.equals("known_entities")
                            ? null
                            : id.equals("known_entities")
                                    ? (double) total
                                    : (double) numerator / total;
            record(s, id, numerator, total, value, quality, Map.of());
        }
        for (String operation : List.of("CREATED", "DELETED")) {
            long count = repository.countChanges(s, operation);
            record(
                    s,
                    operation.equals("CREATED") ? "added_entities" : "removed_entities",
                    count,
                    total,
                    (double) count,
                    "OBSERVED_SCOPE_ONLY",
                    Map.of());
        }
        var collectionConfig = repository.config(s);
        if (Set.of("HOST", "SERVICE").contains(s.domain().name())) {
            boolean known = collectionConfig.path("ownershipEnabled").asBoolean(false);
            long orphans = total - counts.owned();
            record(
                    s,
                    "orphaned_entities",
                    orphans,
                    total,
                    known && uncertain == 0 ? (double) orphans : null,
                    known ? "OBSERVED_SCOPE_ONLY" : "UNAVAILABLE",
                    Map.of());
            var required = collectionConfig.path("requiredTags");
            if (required.isArray() && !required.isEmpty()) {
                long conformant = repository.countRequiredTags(s, required);
                record(
                        s,
                        "required_tag_coverage",
                        conformant,
                        total,
                        total == 0 || uncertain > 0 ? null : (double) conformant / total,
                        uncertain > 0 ? "PARTIAL" : "OBSERVED_SCOPE_ONLY",
                        Map.of("requiredKeys", required));
            } else record(s, "required_tag_coverage", 0, total, null, "UNAVAILABLE", Map.of());
        }
        record(
                s,
                "collection_completeness",
                1,
                1,
                1.0,
                "COMPLETE",
                Map.of("definition", "all pages downloaded and staging promoted"));
        if (Set.of("HOST", "ACTIVE_GATE_CONFIGURATION").contains(s.domain().name())) {
            for (String indicator :
                    s.domain().name().equals("HOST")
                            ? List.of("oneagent_versions", "host_monitoring_modes")
                            : List.of("activegate_versions")) {
                // SQL expressions come from a fixed catalog; no supplied identifier/path enters SQL
                // text.
                var rows = repository.distribution(s, indicator);
                Map<String, Object> histogram = new TreeMap<>();
                long known = 0;
                for (var row : rows)
                    if (row.category() != null) {
                        histogram.put(row.category().toString(), row.count());
                        known += row.count();
                    }
                record(
                        s,
                        indicator,
                        known,
                        total,
                        known == 0 ? null : (double) known,
                        known < total ? "PARTIAL" : "OBSERVED_SCOPE_ONLY",
                        histogram);
            }
        }
        if (Set.of("SLO_CONFIGURATION", "ALERTING_POLICY", "MONITORING_CONFIGURATION")
                .contains(s.domain().name())) {
            for (boolean enabled : List.of(true, false)) {
                long count = repository.countEnabled(s, enabled);
                record(
                        s,
                        enabled ? "enabled_configurations" : "disabled_configurations",
                        count,
                        total,
                        (double) count,
                        "EXPLICIT_ENABLED_FIELD_ONLY",
                        Map.of());
            }
        }
    }

    private void record(
            ObservationScope s,
            String indicator,
            long numerator,
            long denominator,
            Double value,
            String quality,
            Map<String, ?> dimensions) {
        repository.insert(
                new IndicatorSnapshot(
                        s.tenant(),
                        s.environment(),
                        s.domain().name(),
                        indicator,
                        s.at(),
                        numerator,
                        denominator,
                        value,
                        quality,
                        dimensions));
    }
}
