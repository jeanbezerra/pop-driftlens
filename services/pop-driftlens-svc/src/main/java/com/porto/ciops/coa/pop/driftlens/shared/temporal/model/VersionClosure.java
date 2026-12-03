package com.porto.ciops.coa.pop.driftlens.shared.temporal.model;

import java.time.*;
import java.util.*;

public record VersionClosure(UUID versionId, Instant validTo) {}
