package com.buukle.agent.insight.module.dataset.dto;

import lombok.Data;

import java.math.BigDecimal;

/** Candidate row produced by a rule query over JSONB rows. */
@Data
public class FindingCandidate {

    private String ruleId;
    private Integer rowNo;
    private String objectKey;
    private BigDecimal amount;
}
