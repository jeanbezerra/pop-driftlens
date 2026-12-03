package com.porto.ciops.coa.pop.driftlens.provider.dto;

import jakarta.validation.constraints.*;

import org.springframework.web.bind.annotation.*;

import java.util.*;

public record CreateEnvironmentRequest(
        @NotNull UUID id,
        @NotBlank @Size(max = 200) String tenantName,
        @NotBlank @Size(max = 200) String name,
        @NotBlank String baseUrl,
        @NotBlank String secretRef) {}
