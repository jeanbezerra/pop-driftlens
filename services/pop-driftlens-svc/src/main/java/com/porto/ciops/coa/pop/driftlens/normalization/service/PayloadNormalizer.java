package com.porto.ciops.coa.pop.driftlens.normalization.service;

import com.porto.ciops.coa.pop.driftlens.normalization.model.NormalizationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.*;

import java.util.*;
import java.util.regex.Pattern;

@Component
public class PayloadNormalizer {

    public static final String VERSION = "1";

    private static final Pattern SENSITIVE_KEY =
            Pattern.compile(
                    "(?i).*(password|passwd|secret|token|authorization|credential|webhook|api.?key|private.?key|connectionstring).*|(?i)^(url|uri|endpoint|headers)$");

    private static final Pattern SECRET_VALUE =
            Pattern.compile(
                    "(?i)(dt0[a-z0-9]{2}\\.[a-z0-9._-]+|bearer\\s+\\S+|api-token\\s+\\S+|https?://\\S+)");

    private static final Set<String> VOLATILE =
            Set.of(
                    "lastSeenTms",
                    "firstSeenTms",
                    "lastSeenTimestamp",
                    "lastCommunicationTimestamp",
                    "collectionTimestamp",
                    "requestId",
                    "paginationToken",
                    "nextPageKey",
                    "modified",
                    "created",
                    "updateToken");

    private static final Set<String> ACTIVE_GATE_VOLATILE =
            Set.of("offlineSince", "autoUpdateStatus", "connectedHosts", "misconfigured");

    public JsonNode sanitize(JsonNode input) {
        return visit(input, null, "", Set.of(), false);
    }

    public JsonNode normalize(DomainType domain, JsonNode input, Set<String> excludedPaths) {
        return visit(input, domain, "", excludedPaths, true);
    }

    public JsonNode normalize(DomainType domain, JsonNode input, NormalizationPolicy policy) {
        return semantic(
                normalize(domain, select(input, "", policy.included()), policy.excluded()),
                "",
                policy);
    }

    private JsonNode semantic(JsonNode node, String path, NormalizationPolicy policy) {
        if (node.isString() && policy.timestampPaths().contains(path))
            return StringNode.valueOf(
                    java.time.OffsetDateTime.parse(node.asText()).toInstant().toString());
        if (node.isObject()) {
            var result = Json.MAPPER.createObjectNode();
            for (String key : node.propertyNames())
                result.set(
                        key,
                        semantic(
                                node.path(key),
                                path + "/" + key.replace("~", "~0").replace("/", "~1"),
                                policy));
            return result;
        }
        if (node.isArray()) {
            var values = new ArrayList<JsonNode>();
            node.forEach(n -> values.add(semantic(n, path + "/*", policy)));
            if (policy.unorderedPaths().contains(path))
                values.sort(Comparator.comparing(Json::write));
            var result = Json.MAPPER.createArrayNode();
            values.forEach(result::add);
            return result;
        }
        return node;
    }

    private JsonNode select(JsonNode node, String path, Set<String> included) {
        if (included.isEmpty() || !node.isObject()) return node;
        var result = Json.MAPPER.createObjectNode();
        for (String key : node.propertyNames()) {
            String child = path + "/" + key.replace("~", "~0").replace("/", "~1");
            if (included.stream()
                    .anyMatch(
                            p ->
                                    p.equals(child)
                                            || p.startsWith(child + "/")
                                            || child.startsWith(p + "/")))
                result.set(key, select(node.path(key), child, included));
        }
        return result;
    }

    private JsonNode visit(
            JsonNode node,
            DomainType domain,
            String path,
            Set<String> excluded,
            boolean normalize) {
        if (node.isObject()) {
            var result = Json.MAPPER.createObjectNode();
            var names = new TreeSet<String>();
            node.propertyNames().forEach(names::add);
            for (String name : names) {
                String child = path + "/" + name.replace("~", "~0").replace("/", "~1");
                if (SENSITIVE_KEY.matcher(name).matches() || excluded.contains(child)) continue;
                if (normalize
                        && (VOLATILE.contains(name)
                                || domain == DomainType.ACTIVE_GATE_CONFIGURATION
                                        && ACTIVE_GATE_VOLATILE.contains(name))) continue;
                result.set(name, visit(node.get(name), domain, child, excluded, normalize));
            }
            return result;
        }
        if (node.isArray()) {
            var values = new ArrayList<JsonNode>();
            node.forEach(n -> values.add(visit(n, domain, path + "/*", excluded, normalize)));
            // Only contract-defined sets are sorted. Rules/conditions and unknown arrays preserve
            // order.
            if (normalize
                    && Set.of("/tags", "/managementZones", "/environments", "/networkAddresses")
                            .contains(path)) values.sort(Comparator.comparing(Json::write));
            var result = Json.MAPPER.createArrayNode();
            values.forEach(result::add);
            return result;
        }
        if (node.isNumber())
            return normalize ? DecimalNode.valueOf(node.decimalValue().stripTrailingZeros()) : node;
        if (node.isString())
            return StringNode.valueOf(SECRET_VALUE.matcher(node.asText()).replaceAll("[REDACTED]"));
        return node;
    }
}
