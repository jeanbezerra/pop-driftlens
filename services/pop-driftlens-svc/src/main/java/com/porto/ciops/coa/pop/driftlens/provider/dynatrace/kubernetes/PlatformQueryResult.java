package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

import tools.jackson.databind.JsonNode;

public record PlatformQueryResult(JsonNode records, boolean partial, long scannedBytes) {}
