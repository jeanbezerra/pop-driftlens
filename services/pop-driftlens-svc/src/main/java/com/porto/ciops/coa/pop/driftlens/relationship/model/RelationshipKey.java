package com.porto.ciops.coa.pop.driftlens.relationship.model;

import java.util.*;

public record RelationshipKey(
        UUID source, String target, String domain, String type, String origin) {}
