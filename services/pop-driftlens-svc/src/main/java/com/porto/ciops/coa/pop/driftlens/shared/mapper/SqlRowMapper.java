package com.porto.ciops.coa.pop.driftlens.shared.mapper;

import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import java.sql.Timestamp;
import java.util.*;

public final class SqlRowMapper {
    private SqlRowMapper() {}

    public static Map<String, Object> clean(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        row.forEach(
                (k, v) ->
                        result.put(
                                k,
                                v == null
                                        ? null
                                        : Set.of(
                                                                "payload",
                                                                "patch",
                                                                "metadata",
                                                                "definition",
                                                                "config",
                                                                "before",
                                                                "after",
                                                                "dimensions")
                                                        .contains(k)
                                                ? Json.read(v.toString())
                                                : v instanceof Timestamp t
                                                        ? t.toInstant().toString()
                                                        : v));
        return result;
    }
}
