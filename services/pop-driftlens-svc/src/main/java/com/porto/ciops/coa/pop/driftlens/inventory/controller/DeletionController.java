package com.porto.ciops.coa.pop.driftlens.inventory.controller;

import com.porto.ciops.coa.pop.driftlens.inventory.dto.DeletionConfirmationRequest;
import com.porto.ciops.coa.pop.driftlens.inventory.service.DeletionService;
import com.porto.ciops.coa.pop.driftlens.shared.security.service.CurrentAccessScope;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
public class DeletionController {
    private final CurrentAccessScope accessScope;

    private final DeletionService service;

    public DeletionController(DeletionService service, CurrentAccessScope accessScope) {
        this.accessScope = accessScope;
        this.service = service;
    }

    @PostMapping("/api/v1/entities/{id}/deletion-confirmations")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void confirm(
            @PathVariable UUID id, @Valid @RequestBody DeletionConfirmationRequest body) {
        service.confirm(accessScope.current(), id, body.reason());
    }
}
