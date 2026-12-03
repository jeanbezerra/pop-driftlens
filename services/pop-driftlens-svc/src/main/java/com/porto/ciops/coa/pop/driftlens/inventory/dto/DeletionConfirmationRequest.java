package com.porto.ciops.coa.pop.driftlens.inventory.dto;

import jakarta.validation.constraints.*;

import org.springframework.web.bind.annotation.*;

public record DeletionConfirmationRequest(@NotBlank @Size(max = 500) String reason) {}
