package com.porto.ciops.coa.pop.driftlens.identity.dto;

import jakarta.validation.constraints.*;
import java.util.Set;
import java.util.UUID;

public record UpdateUserRequest(@NotNull Boolean enabled, @NotEmpty @Size(max=3) Set<@NotBlank String> roles,
        @NotNull @Size(max=200) Set<@NotNull UUID> environments) {}
