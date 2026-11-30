package com.buukle.agent.insight.module.finding.dto;

import java.time.LocalDate;

/** Assigns an accountable owner and deadline to a finding. */
public record FindingAssignmentDTO(
        String ownerName,
        String ownerDepartment,
        LocalDate dueDate) {
}
