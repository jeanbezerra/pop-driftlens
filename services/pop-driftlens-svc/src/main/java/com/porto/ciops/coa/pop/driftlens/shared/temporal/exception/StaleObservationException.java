package com.porto.ciops.coa.pop.driftlens.shared.temporal.exception;

public class StaleObservationException extends RuntimeException {

    public StaleObservationException() {
        super("STALE_OBSERVATION");
    }
}
