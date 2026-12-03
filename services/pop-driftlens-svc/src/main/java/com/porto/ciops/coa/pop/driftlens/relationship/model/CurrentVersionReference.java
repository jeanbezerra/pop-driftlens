package com.porto.ciops.coa.pop.driftlens.relationship.model;

import java.time.*;
import java.util.*;

public record CurrentVersionReference(UUID entity, UUID version) {}
