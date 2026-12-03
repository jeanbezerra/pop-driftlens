package com.porto.ciops.coa.pop.driftlens.assessment.model;

public record AssessmentRuleTemplate(
        String name, String path, String operator, String classification, String criticality) {}
