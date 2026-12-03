package com.porto.ciops.coa.pop.driftlens.indicator.model;

import java.time.*;
import java.util.*;

public record IndicatorCounts(long total, long uncertain, long tagged, long owned) {}
