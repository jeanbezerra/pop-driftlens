package com.porto.ciops.coa.pop.driftlens.collection.dto;

import jakarta.validation.constraints.*;

import org.springframework.web.bind.annotation.*;

import java.util.*;

public record SyncRequest(@NotBlank String mode) {}
