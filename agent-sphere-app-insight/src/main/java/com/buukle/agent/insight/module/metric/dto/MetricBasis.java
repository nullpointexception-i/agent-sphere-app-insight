package com.buukle.agent.insight.module.metric.dto;

import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.Map;

/** Aggregate inputs and the confirmed source identity; never include row-level data. */
public record MetricBasis(Long rowCount, Map<String, BigDecimal> inputs, Map<String, Long> sourceVersionIds,
                          ImportSourceVO source, String reason) {
    public MetricBasis(Long rowCount, Map<String, BigDecimal> inputs, Map<String, Long> sourceVersionIds,
                       ImportSourceVO source) {
        this(rowCount, inputs, sourceVersionIds, source, null);
    }

    public MetricBasis(Long rowCount, Map<String, BigDecimal> inputs) {
        this(rowCount, inputs, null, null, null);
    }

    public MetricBasis(Long rowCount, Map<String, BigDecimal> inputs, Map<String, Long> sourceVersionIds) {
        this(rowCount, inputs, sourceVersionIds, null, null);
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    public String missingInputs() {
        if (inputs == null) {
            return "";
        }
        return String.join(", ", inputs.entrySet().stream().filter(entry -> entry.getValue() == null)
                .map(Map.Entry::getKey).sorted().toList());
    }

    public String encode() {
        try {
            return JSON.writeValueAsString(this);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("cannot save metric basis", e);
        }
    }

    public static MetricBasis read(String sourceRef) {
        if (sourceRef == null || sourceRef.isBlank()) {
            return null;
        }
        try {
            return JSON.readValue(sourceRef, MetricBasis.class);
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
