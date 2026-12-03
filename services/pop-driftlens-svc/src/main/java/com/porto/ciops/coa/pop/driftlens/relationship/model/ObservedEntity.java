package com.porto.ciops.coa.pop.driftlens.relationship.model;

import com.porto.ciops.coa.pop.driftlens.provider.model.ProviderObservation;

import java.util.*;

public record ObservedEntity(UUID entity, ProviderObservation observation) {}
