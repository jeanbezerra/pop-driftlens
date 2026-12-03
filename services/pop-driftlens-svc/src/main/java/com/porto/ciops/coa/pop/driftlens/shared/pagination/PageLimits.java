package com.porto.ciops.coa.pop.driftlens.shared.pagination;

public final class PageLimits {
    private PageLimits() {}

    public static void validate(int limit) {
        if (limit < 1 || limit > 500) throw new IllegalArgumentException();
    }
}
