package com.porto.ciops.coa.pop.driftlens.normalization.service;

import static org.assertj.core.api.Assertions.*;

import com.porto.ciops.coa.pop.driftlens.changedetection.service.JsonPatch;
import com.porto.ciops.coa.pop.driftlens.normalization.model.NormalizationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.model.DomainType;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.junit.jupiter.api.Test;

import java.util.Set;

class NormalizationTest {

    PayloadNormalizer normalizer = new PayloadNormalizer();

    @Test
    void numbersPropertiesAndSetsAreCanonicalButRuleOrderIsSignificant() {
        var a =
                normalizer.normalize(
                        DomainType.HOST,
                        Json.read("{\"n\":1.0,\"tags\":[\"b\",\"a\"],\"lastSeenTms\":100}"),
                        Set.of());
        var b =
                normalizer.normalize(
                        DomainType.HOST, Json.read("{\"tags\":[\"a\",\"b\"],\"n\":1}"), Set.of());
        assertThat(Json.hash(Json.write(a))).isEqualTo(Json.hash(Json.write(b)));
        assertThat(
                        normalizer.normalize(
                                DomainType.MONITORING_CONFIGURATION,
                                Json.read("{\"rules\":[1,2]}"),
                                Set.of()))
                .isNotEqualTo(
                        normalizer.normalize(
                                DomainType.MONITORING_CONFIGURATION,
                                Json.read("{\"rules\":[2,1]}"),
                                Set.of()));
    }

    @Test
    void nestedSecretsAndUrlsDoNotSurviveSanitization() {
        String safe =
                Json.write(
                        normalizer.sanitize(
                                Json.read(
                                        "{\"nested\":{\"apiToken\":\"never-store\",\"password\":\"password-value\",\"description\":\"send"
                                            + " https://sensitive.example/path?secret=123\"}}")));
        assertThat(safe).doesNotContain("never-store", "password-value", "sensitive.example");
    }

    @Test
    void optionalNullIsDistinctFromMissingAndPointersAreEscaped() {
        assertThat(
                        JsonPatch.between(Json.read("{\"a/b~\":null}"), Json.read("{\"a/b~\":1}"))
                                .toString())
                .contains("/a~1b~0", "replace");
        assertThat(JsonPatch.between(Json.read("{}"), Json.read("{\"x\":null}")).toString())
                .contains("add", "null");
    }

    @Test
    void timestampsAndArraysNormalizeOnlyUnderAnExplicitVersionedPolicy() {
        var policy =
                new NormalizationPolicy(
                        "time-v1", Set.of(), Set.of(), Set.of("/at"), Set.of("/set"));
        var a =
                normalizer.normalize(
                        DomainType.HOST,
                        Json.read("{\"at\":\"2026-12-03T00:00:00Z\",\"set\":[2,1]}"),
                        policy);
        var b =
                normalizer.normalize(
                        DomainType.HOST,
                        Json.read("{\"at\":\"2026-12-02T21:00:00-03:00\",\"set\":[1,2]}"),
                        policy);
        assertThat(a).isEqualTo(b);
    }
}
