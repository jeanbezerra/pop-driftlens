package com.porto.ciops.coa.pop.driftlens.shared.security.model;

import java.util.List;

/** Permission mapping for externally authenticated roles. Local identities load it from PostgreSQL. */
public final class RbacPermissions {
    private RbacPermissions() {}

    public static List<String> forRole(String role) {
        return switch (role) {
            case "READER" -> List.of("API_READ");
            case "OPERATOR" -> List.of("API_READ", "COLLECTION_WRITE");
            case "ADMIN" -> List.of("API_READ", "COLLECTION_WRITE", "ENVIRONMENT_MANAGE",
                    "NORMALIZATION_MANAGE", "ASSESSMENT_MANAGE", "DELETION_CONFIRM",
                    "SECURITY_MANAGE");
            default -> List.of();
        };
    }
}
