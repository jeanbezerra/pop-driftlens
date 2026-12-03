package com.porto.ciops.coa.pop.driftlens.collection.storage;

import com.porto.ciops.coa.pop.driftlens.collection.model.RawObjectMetadata;
import com.porto.ciops.coa.pop.driftlens.normalization.service.PayloadNormalizer;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

import java.nio.file.*;
import java.time.*;
import java.util.*;

@Component
public class LocalRawStore implements RawStore {

    private final Path root;

    private final PayloadNormalizer normalizer;

    public LocalRawStore(
            @Value("${driftlens.raw-directory}") String root, PayloadNormalizer normalizer) {
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.normalizer = normalizer;
    }

    public RawObjectMetadata write(
            String provider,
            UUID tenant,
            UUID environment,
            String domain,
            UUID execution,
            int page,
            String operation,
            JsonNode safeRaw) {
        var now = Instant.now();
        var date = now.atZone(ZoneOffset.UTC);
        String key =
                "%s/%s/%s/%s/%04d/%02d/%02d/%s/%06d.json"
                        .formatted(
                                provider,
                                tenant,
                                environment,
                                domain,
                                date.getYear(),
                                date.getMonthValue(),
                                date.getDayOfMonth(),
                                execution,
                                page);
        String content = Json.write(normalizer.sanitize(safeRaw));
        try {
            Path file = resolve(key);
            Files.createDirectories(file.getParent());
            Path temporary = Files.createTempFile(file.getParent(), "page-", ".tmp");
            Files.writeString(temporary, content);
            Files.move(
                    temporary,
                    file,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            Files.writeString(
                    resolve(key + ".meta"),
                    Json.write(
                            Map.of(
                                    "executionId",
                                    execution,
                                    "collectedAt",
                                    now.toString(),
                                    "operation",
                                    operation,
                                    "page",
                                    page,
                                    "checksum",
                                    Json.hash(content),
                                    "status",
                                    "STAGED")));
            return new RawObjectMetadata(key, Json.hash(content), now);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("RAW_WRITE_FAILED");
        }
    }

    public JsonNode read(String key, String checksum) {
        try {
            String content = Files.readString(resolve(key));
            if (!Json.hash(content).equals(checksum))
                throw new IllegalStateException("RAW_CHECKSUM_MISMATCH");
            return Json.read(content);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("RAW_UNAVAILABLE");
        }
    }

    public void expire(Instant before) {
        if (!Files.isDirectory(root)) return;
        try (var files = Files.walk(root)) {
            files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .forEach(
                            path -> {
                                try {
                                    if (Files.getLastModifiedTime(path)
                                            .toInstant()
                                            .isBefore(before)) Files.delete(path);
                                } catch (java.io.IOException e) {
                                    throw new IllegalStateException("RAW_RETENTION_FAILED");
                                }
                            });
        } catch (java.io.IOException e) {
            throw new IllegalStateException("RAW_RETENTION_FAILED");
        }
    }

    private Path resolve(String key) {
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root)) throw new IllegalArgumentException("Invalid raw key");
        return path;
    }
}
