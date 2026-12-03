package com.porto.ciops.coa.pop.driftlens.changedetection.repository;

import com.porto.ciops.coa.pop.driftlens.changedetection.model.ChangedAttribute;
import com.porto.ciops.coa.pop.driftlens.changedetection.model.DetectedChange;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.*;

@Repository
public class ChangeRepository {
    private final JdbcTemplate jdbc;

    public ChangeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insertChanges(List<DetectedChange> changes) {
        if (changes.isEmpty()) return;
        jdbc.batchUpdate(
                "INSERT INTO"
                    + " pop_driftlens_svc.entity_change(id,tenant_id,entity_id,previous_version_id,current_version_id,operation,detected_at,patch,technical,subject_type,before_context,after_context)"
                    + " VALUES (?,?,?,?,?,?,?,?::jsonb,?,?,?::jsonb,?::jsonb)",
                changes.stream()
                        .map(
                                c ->
                                        new Object[] {
                                            c.id(),
                                            c.tenant(),
                                            c.entity(),
                                            c.previousVersion(),
                                            c.currentVersion(),
                                            c.operation(),
                                            Timestamp.from(c.detectedAt()),
                                            Json.write(c.patch()),
                                            c.technical(),
                                            c.subjectType(),
                                            c.beforeContext() == null
                                                    ? null
                                                    : Json.write(c.beforeContext()),
                                            c.afterContext() == null
                                                    ? null
                                                    : Json.write(c.afterContext())
                                        })
                        .toList());
    }

    public void insertAttributes(List<ChangedAttribute> attributes) {
        if (attributes.isEmpty()) return;
        jdbc.batchUpdate(
                "INSERT INTO"
                    + " pop_driftlens_svc.entity_change_attribute(change_id,ordinal,path,operation,previous_value,current_value,category)"
                    + " VALUES (?,?,?,?,?::jsonb,?::jsonb,?)",
                attributes.stream()
                        .map(
                                a ->
                                        new Object[] {
                                            a.change(),
                                            a.ordinal(),
                                            a.path(),
                                            a.operation(),
                                            a.previousValue() == null
                                                            || a.previousValue().isMissingNode()
                                                    ? null
                                                    : Json.write(a.previousValue()),
                                            a.currentValue() == null
                                                    ? null
                                                    : Json.write(a.currentValue()),
                                            a.category()
                                        })
                        .toList());
    }
}
