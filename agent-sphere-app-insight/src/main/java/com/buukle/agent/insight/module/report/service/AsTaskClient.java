package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.config.AsChapterProperties;
import com.buukle.agent.insight.config.AsProperties;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_INVALID_BODY;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_NOT_AUTHORIZED;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_NOT_CONFIGURED;

/**
 * Chapter writing as AS agent tasks (open API, caller auth by SSO code + subject + business
 * type). Insight owns the writing contract; the AS task status is never trusted as proof of
 * a valid chapter — local verification is the final judge.
 */
@Component
public class AsTaskClient {
    /** Mirrors the AS task state machine; there is no separate TIMEOUT state. */
    enum TaskStatus { QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED }

    /** AS marks a timed-out task FAILED with this error payload; the underlying run keeps going. */
    static final String TASK_TIMEOUT_ERROR = "task poll timeout";
    private static final Logger log = LoggerFactory.getLogger(AsTaskClient.class);
    private static final String TASKS = "/api/v1/api/tasks";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final int MIN_TASK_TIMEOUT_SECONDS = 60;
    private static final int MAX_TASK_TIMEOUT_SECONDS = 14400;
    private final AsChapterProperties config;
    private final AsCallerClient caller;
    private final RestClient http;
    private final ObjectMapper json;

    public AsTaskClient(AsProperties as, AsChapterProperties config, AsCallerClient caller, ObjectMapper json) {
        this.config = config;
        this.caller = caller;
        this.json = json;
        this.http = AsHttp.client(as.baseUrl(), REQUEST_TIMEOUT);
    }

    /** Resolves and returns the submitter's SSO subject after the chapter gates pass. */
    public String authorize(AsClaims claims, String authorization) {
        if (!AsCallerClient.validCode(config.businessType()) || !validTaskTimeout()) {
            throw new ChapterFailure(AS_NOT_CONFIGURED);
        }
        return caller.resolveSubject(claims, authorization);
    }

    private boolean validTaskTimeout() {
        return config.taskTimeoutSeconds() >= MIN_TASK_TIMEOUT_SECONDS
                && config.taskTimeoutSeconds() <= MAX_TASK_TIMEOUT_SECONDS;
    }

    /**
     * Submits one chapter task and returns its AS task id. AS renders only goal, config and
     * expectedOutput into the model prompt; context is stored for tracing but never rendered, so
     * the model-facing writing contract must travel via {@code taskConfig}.
     */
    public long submit(String subject, String goal, JsonNode context, JsonNode taskConfig, JsonNode expectedOutput) {
        requireSubject(subject);
        JsonNode response = AsHttp.send(http.post().uri(TASKS).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("goal", goal, "context", context, "config", taskConfig, "expectedOutput", expectedOutput,
                        "code", config.providerCode(), "subject", subject,
                        "businessType", config.businessType(),
                        "taskTimeoutSeconds", config.taskTimeoutSeconds())), json);
        long id = response.path("id").asLong(0);
        if (id <= 0) throw new ChapterFailure(AS_INVALID_BODY);
        return id;
    }

    record TaskView(TaskStatus status, String resultJson) { }

    /** Polls one task; unknown states map to RUNNING so the wall-clock deadline stays in charge. */
    public TaskView get(long taskId, String subject) {
        requireSubject(subject);
        JsonNode response = AsHttp.send(http.get().uri(builder -> builder.path(TASKS + "/" + taskId)
                .queryParam("code", config.providerCode()).queryParam("subject", subject)
                .queryParam("businessType", config.businessType()).build()), json);
        TaskStatus status;
        try {
            status = TaskStatus.valueOf(response.path("status").asText());
        } catch (IllegalArgumentException unknown) {
            status = TaskStatus.RUNNING;
        }
        return new TaskView(status, response.path("resultJson").textValue());
    }

    /** Best effort: AS timeout does not stop the underlying run, so callers stop explicitly. */
    public void stop(long taskId, String subject) {
        if (!AsCallerClient.validSubject(subject)) return;
        try {
            AsHttp.send(http.post().uri(builder -> builder.path(TASKS + "/" + taskId + "/stop")
                    .queryParam("code", config.providerCode()).queryParam("subject", subject)
                    .queryParam("businessType", config.businessType()).build()), json);
        } catch (RuntimeException e) {
            log.warn("stopping AS task {} failed: {}", taskId, e.getMessage());
        }
    }

    private void requireSubject(String subject) {
        if (!AsCallerClient.validSubject(subject)) throw new ChapterFailure(AS_NOT_AUTHORIZED);
    }
}