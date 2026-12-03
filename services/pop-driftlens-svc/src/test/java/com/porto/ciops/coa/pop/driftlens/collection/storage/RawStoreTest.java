package com.porto.ciops.coa.pop.driftlens.collection.storage;

import static org.assertj.core.api.Assertions.*;

import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.UUID;

class RawStoreTest {

    @TempDir Path directory;

    @Test
    void rawIsSanitizedChecksummedAndExpired() throws Exception {
        var store = new LocalRawStore(directory.toString(), new PayloadNormalizer());
        var stored =
                store.write(
                        "DYNATRACE",
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "ALERTING_POLICY",
                        UUID.randomUUID(),
                        1,
                        "/api/v2/settings/objects",
                        Json.read("{\"password\":\"never-store\",\"name\":\"test\"}"));
        assertThat(store.read(stored.key(), stored.checksum()).toString())
                .doesNotContain("never-store");
        Files.writeString(directory.resolve(stored.key()), "tampered");
        assertThatThrownBy(() -> store.read(stored.key(), stored.checksum()))
                .hasMessage("RAW_CHECKSUM_MISMATCH");
        assertThatThrownBy(() -> store.read("../../outside", "bad"))
                .isInstanceOf(IllegalArgumentException.class);
        store.expire(java.time.Instant.now().plusSeconds(1));
        assertThat(Files.exists(directory.resolve(stored.key()))).isFalse();
    }
}
