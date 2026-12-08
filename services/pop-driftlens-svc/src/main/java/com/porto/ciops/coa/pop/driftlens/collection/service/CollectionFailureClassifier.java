package com.porto.ciops.coa.pop.driftlens.collection.service;

import com.porto.ciops.coa.pop.driftlens.collection.exception.CollectionCancelledException;
import com.porto.ciops.coa.pop.driftlens.provider.exception.ProviderException;
import com.porto.ciops.coa.pop.driftlens.shared.temporal.exception.StaleObservationException;

import java.util.Set;

public final class CollectionFailureClassifier {
    private CollectionFailureClassifier() {}

    public static String code(Exception failure) {
        if (failure instanceof CollectionCancelledException) return "CANCELLED";
        if (failure instanceof com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes.PlatformQueryException) return failure.getMessage();
        if (failure instanceof ProviderException) return failure.getMessage();
        if (failure instanceof StaleObservationException) return "STALE_OBSERVATION";
        if (failure instanceof org.springframework.dao.DataAccessException)
            return "PERSISTENCE_FAILED";
        if (failure instanceof tools.jackson.core.JacksonException
                || failure instanceof java.time.DateTimeException) return "NORMALIZATION_FAILED";
        String message = failure.getMessage() == null ? "" : failure.getMessage();
        return Set.of(
                                "REPLAY_SOURCE_EXPIRED",
                                "REPLAY_SCOPE_CHANGED",
                                "ENVIRONMENT_DISABLED",
                                "RAW_WRITE_FAILED",
                                "SECRET_UNAVAILABLE")
                        .contains(message)
                ? message
                : "COLLECTION_FAILED";
    }
}
