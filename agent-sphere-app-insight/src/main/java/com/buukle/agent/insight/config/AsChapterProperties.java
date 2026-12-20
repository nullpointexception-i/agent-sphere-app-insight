package com.buukle.agent.insight.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Chapter writing runs as AS agent tasks. Enable only for an AS deployment with explicit
 * tenant, SSO and retention approval; AS persists task logs and results.
 */
@ConfigurationProperties(prefix = "insight.as.chapter")
public record AsChapterProperties(Long tenantId, String providerCode, String businessType,
                                  boolean identityConfirmed, boolean retentionAccepted,
                                  @DefaultValue("600") int taskTimeoutSeconds,
                                  @DefaultValue("15m") Duration chapterDeadline,
                                  @DefaultValue("3s") Duration pollInterval) {
}