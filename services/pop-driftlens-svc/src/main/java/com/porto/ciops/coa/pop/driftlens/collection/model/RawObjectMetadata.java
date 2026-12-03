package com.porto.ciops.coa.pop.driftlens.collection.model;

import java.time.Instant;

public record RawObjectMetadata(String key, String checksum, Instant collectedAt) {}
