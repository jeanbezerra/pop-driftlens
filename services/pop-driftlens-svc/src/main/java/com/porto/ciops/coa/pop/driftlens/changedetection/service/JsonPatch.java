package com.porto.ciops.coa.pop.driftlens.changedetection.service;

import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;

import java.util.TreeSet;

/** RFC 6902: object recursion, atomic array replacement, escaped JSON Pointer paths. */
public final class JsonPatch {

    private JsonPatch() {}

    public static ArrayNode between(JsonNode before, JsonNode after) {
        var result = Json.MAPPER.createArrayNode();
        diff(before, after, "", result);
        return result;
    }

    private static void diff(JsonNode before, JsonNode after, String path, ArrayNode out) {
        if (java.util.Objects.equals(before, after)) return;
        if (before != null && after != null && before.isObject() && after.isObject()) {
            var names = new TreeSet<String>();
            before.propertyNames().forEach(names::add);
            after.propertyNames().forEach(names::add);
            names.forEach(
                    name ->
                            diff(
                                    before.get(name),
                                    after.get(name),
                                    path + "/" + name.replace("~", "~0").replace("/", "~1"),
                                    out));
        } else {
            var op =
                    Json.MAPPER
                            .createObjectNode()
                            .put(
                                    "op",
                                    before == null ? "add" : after == null ? "remove" : "replace")
                            .put("path", path);
            if (after != null) op.set("value", after);
            out.add(op);
        }
    }
}
