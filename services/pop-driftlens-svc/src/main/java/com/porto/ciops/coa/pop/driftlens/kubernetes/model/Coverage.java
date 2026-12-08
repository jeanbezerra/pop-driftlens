package com.porto.ciops.coa.pop.driftlens.kubernetes.model;

public record Coverage(String source, String status, String code, int records, long scannedBytes) {}
