package com.porto.ciops.coa.pop.driftlens.provider.dto;

import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;

public record CreateEnvironmentRequest(
    @NotNull UUID id,
    @NotBlank @Size(max = 200) String tenantName,
    @NotBlank @Size(max = 200) String name,
    @NotBlank String baseUrl,
    String secretRef,
    UUID credentialId) {
  public CreateEnvironmentRequest(
      UUID id, String tenantName, String name, String baseUrl, String secretRef) {
    this(id, tenantName, name, baseUrl, secretRef, null);
  }
}
