package com.porto.ciops.coa.pop.driftlens.kubernetes.dto;

import java.util.UUID;

public record PlatformConnectionRequest(String platformUrl, UUID credentialId) {}
