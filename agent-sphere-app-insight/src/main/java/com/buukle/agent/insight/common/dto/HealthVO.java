package com.buukle.agent.insight.common.dto;

/** Minimal health payload; never expose secrets or build paths. */
public record HealthVO(String status, String application, String version) {
}
