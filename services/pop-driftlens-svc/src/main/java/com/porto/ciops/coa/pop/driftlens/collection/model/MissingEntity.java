package com.porto.ciops.coa.pop.driftlens.collection.model;

import java.time.*;
import java.util.*;

public record MissingEntity(UUID entity, int missingCount) {}
