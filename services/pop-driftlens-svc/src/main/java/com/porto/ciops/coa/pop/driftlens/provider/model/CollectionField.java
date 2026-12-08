package com.porto.ciops.coa.pop.driftlens.provider.model;

/** Public configuration metadata for a collector. Credentials never belong to these fields. */
public record CollectionField(String key, String label, String type, boolean required,
        Object defaultValue, String description) {}
