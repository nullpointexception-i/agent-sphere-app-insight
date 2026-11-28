package com.buukle.agent.insight.module.ai.dto;

/** Stable reference to an object owned by this application. */
public record EntityRef(String type, String key, String source) {
}
