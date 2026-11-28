package com.buukle.agent.insight.module.dataset.dto;

/** One quality check result. */
public record QualityCheckVO(String checkType, String status, String detail) {
}
