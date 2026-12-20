package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.config.AsChapterProperties;
import com.buukle.agent.insight.config.AsOutlineProperties;
import com.buukle.agent.insight.config.AsProperties;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_EMPTY_BODY;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_NOT_CONFIGURED;

/**
 * Outline suggestions stay on the synchronous completions channel: a latency-sensitive
 * single-turn preview with its own AS resource and retention approval.
 */
@Component
public class AsOutlineClient {
    private static final String COMPLETIONS = "/api/v1/api/completions";
    private static final Duration MAX_TIMEOUT = Duration.ofSeconds(90);
    private final AsChapterProperties config;
    private final AsOutlineProperties outline;
    private final AsCallerClient caller;
    private final RestClient completions;
    private final ObjectMapper json;

    public AsOutlineClient(AsProperties as, AsChapterProperties config, AsOutlineProperties outline,
                           AsCallerClient caller, ObjectMapper json) {
        this.config = config;
        this.outline = outline;
        this.caller = caller;
        this.json = json;
        this.completions = AsHttp.client(as.baseUrl(), validTimeout() ? outline.timeout() : MAX_TIMEOUT);
    }

    private boolean validTimeout() {
        return outline.timeout() != null && outline.timeout().isPositive()
                && outline.timeout().compareTo(MAX_TIMEOUT) <= 0;
    }

    // A preview finishes in this request; it never creates a report or a background task.
    String suggest(AsClaims claims, String authorization, Object input) {
        String type = outline.businessType();
        if (!outline.retentionAccepted() || !AsCallerClient.validCode(type)
                || type.equalsIgnoreCase(config.businessType())) {
            throw new ChapterFailure(AS_NOT_CONFIGURED);
        }
        String subject = caller.resolveSubject(claims, authorization);
        JsonNode response = AsHttp.send(completions.post().uri(COMPLETIONS).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", config.providerCode(), "subject", subject,
                        "businessType", type, "input", input)), json);
        String content = response.path("content").textValue();
        if (!StringUtils.hasText(content)) throw new ChapterFailure(AS_EMPTY_BODY);
        return content;
    }
}