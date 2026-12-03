package com.porto.ciops.coa.pop.driftlens.collection.storage;

import com.porto.ciops.coa.pop.driftlens.collection.model.RawObjectMetadata;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public interface RawStore {

    RawObjectMetadata write(
            String provider,
            UUID tenant,
            UUID environment,
            String domain,
            UUID execution,
            int page,
            String operation,
            JsonNode safeRaw);

    JsonNode read(String key, String checksum);

    void expire(Instant before);
}
