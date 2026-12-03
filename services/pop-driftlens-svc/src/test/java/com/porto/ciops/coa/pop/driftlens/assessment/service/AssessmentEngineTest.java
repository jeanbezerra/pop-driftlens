package com.porto.ciops.coa.pop.driftlens.assessment.service;

import static org.assertj.core.api.Assertions.*;

import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.junit.jupiter.api.Test;

class AssessmentEngineTest {

    @Test
    void enabledToDisabledIsRegressionOnlyWhenConfigured() {
        var rule =
                Json.read(
                        "{\"path\":\"/enabled\",\"operator\":\"EQUALS\",\"before\":true,\"after\":false,\"classification\":\"REGRESSION\",\"criticality\":\"HIGH\"}");
        AssessmentEngine.validate(rule);
        assertThat(
                        AssessmentEngine.evaluate(
                                        rule,
                                        Json.read("{\"enabled\":true}"),
                                        Json.read("{\"enabled\":false}"),
                                        "HOST",
                                        false,
                                        "UPDATED")
                                .classification())
                .isEqualTo("REGRESSION");
        assertThat(
                        AssessmentEngine.evaluate(
                                        rule,
                                        Json.read("{\"enabled\":true}"),
                                        Json.read("{\"enabled\":false}"),
                                        "HOST",
                                        true,
                                        "UPDATED")
                                .classification())
                .isEqualTo("UNKNOWN");
        assertThat(
                        AssessmentEngine.evaluate(
                                        rule,
                                        Json.read("{\"enabled\":true}"),
                                        Json.read("{\"enabled\":false}"),
                                        "HOST",
                                        false,
                                        "MISSING")
                                .classification())
                .isEqualTo("UNKNOWN");
    }

    @Test
    void scriptsAreRejected() {
        assertThatThrownBy(() -> AssessmentEngine.validate(Json.read("{\"operator\":\"SPEL\"}")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
