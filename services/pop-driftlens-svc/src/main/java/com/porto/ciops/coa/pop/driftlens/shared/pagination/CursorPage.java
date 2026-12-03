package com.porto.ciops.coa.pop.driftlens.shared.pagination;

import com.porto.ciops.coa.pop.driftlens.shared.mapper.SqlRowMapper;

import java.util.*;

public record CursorPage(List<Map<String, Object>> items, UUID nextCursor) {
    public static CursorPage fromRows(List<Map<String, Object>> rows, int limit) {
        boolean more = rows.size() > limit;
        var items = rows.stream().limit(limit).map(SqlRowMapper::clean).toList();
        return new CursorPage(items, more ? (UUID) items.getLast().get("id") : null);
    }
}
