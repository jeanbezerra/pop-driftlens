package com.porto.ciops.coa.pop.driftlens.provider.exception;

import io.github.resilience4j.circuitbreaker.*;
import io.github.resilience4j.ratelimiter.*;

import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;

public class ProviderException extends RuntimeException {

    public ProviderException(String code) {
        super(code);
    }
}
