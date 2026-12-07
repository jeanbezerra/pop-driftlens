package com.porto.ciops.coa.pop.driftlens.identity.dto;

import jakarta.validation.constraints.*;

public record ChangePasswordRequest(String currentPassword, String newPassword) {
    @Override public String toString() { return "ChangePasswordRequest[redacted]"; }
}
