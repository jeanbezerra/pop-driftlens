package com.porto.ciops.coa.pop.driftlens.assessment.service;

import com.porto.ciops.coa.pop.driftlens.assessment.model.AssessmentOutcome;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import tools.jackson.databind.JsonNode;

import java.util.Set;

/** Declarative equality/presence rules. Never evaluates scripts, SpEL or supplied SQL. */
public final class AssessmentEngine {

    private AssessmentEngine() {}

    public static void validate(JsonNode rule) {
        if (!rule.isObject()
                || !rule.path("path").asText("").startsWith("/")
                || !Set.of("EQUALS", "ADDED", "REMOVED", "VERSION_DOWNGRADE")
                        .contains(rule.path("operator").asText(""))
                || !Set.of("IMPROVEMENT", "REGRESSION", "NEUTRAL", "UNKNOWN")
                        .contains(rule.path("classification").asText(""))
                || !Set.of("INFORMATIONAL", "LOW", "MEDIUM", "HIGH", "CRITICAL")
                        .contains(rule.path("criticality").asText("")))
            throw new IllegalArgumentException("Invalid declarative rule");
        if (rule.path("operator").asText().equals("EQUALS") && !rule.has("after"))
            throw new IllegalArgumentException("Equality requires an after value");
        Json.read("{}").at(rule.path("path").asText());
    }

    public static AssessmentOutcome evaluate(
            JsonNode rule,
            JsonNode before,
            JsonNode after,
            String domain,
            boolean technical,
            String operation) {
        if (technical || Set.of("MISSING", "OUT_OF_SCOPE").contains(operation))
            return new AssessmentOutcome(
                    "UNKNOWN", "INFORMATIONAL", "Technical change or incomplete knowledge");
        if (rule.has("domain") && !domain.equals(rule.path("domain").asText())) return null;
        String path = rule.path("path").asText();
        JsonNode old = before == null ? null : before.at(path),
                now = after == null ? null : after.at(path);
        boolean had = present(old), has = present(now);
        boolean matches =
                switch (rule.path("operator").asText()) {
                    case "ADDED" -> !had && has;
                    case "REMOVED" -> had && !has;
                    case "VERSION_DOWNGRADE" ->
                            had && has && compareVersions(old.asText(), now.asText()) > 0;
                    case "EQUALS" ->
                            (rule.has("before") ? rule.path("before").equals(old) : true)
                                    && rule.path("after").equals(now)
                                    && !java.util.Objects.equals(old, now);
                    default -> false;
                };
        return matches
                ? new AssessmentOutcome(
                        rule.path("classification").asText(),
                        rule.path("criticality").asText(),
                        "AssessmentRuleRequest matched " + path)
                : null;
    }

    private static boolean present(JsonNode n) {
        return n != null
                && !n.isMissingNode()
                && !n.isNull()
                && !(n.isArray() && n.isEmpty())
                && !(n.isString() && n.asText().isBlank());
    }

    static int compareVersions(String before, String after) {
        String[] a = before.split("[.\\-]"), b = after.split("[.\\-]");
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            if (!a[i].matches("[0-9]+") || !b[i].matches("[0-9]+")) return 0;
            int c = new java.math.BigInteger(a[i]).compareTo(new java.math.BigInteger(b[i]));
            if (c != 0) return c;
        }
        return Integer.compare(a.length, b.length);
    }
}
