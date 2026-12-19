package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.config.AsChapterProperties;
import com.buukle.agent.insight.config.AsProperties;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_NOT_AUTHORIZED;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_NOT_CONFIGURED;

/**
 * Resolves the caller's raw SSO subject once per submission. The subject is an identity
 * reference, not a credential: it is persisted with the report snapshot so any worker can
 * poll or stop the resulting AS tasks without the user's token.
 */
@Component
public class AsCallerClient {
    private static final String ME = "/api/v1/sso/me";
    private static final Duration IDENTITY_TIMEOUT = Duration.ofSeconds(5);
    static final int CODE_LIMIT = 64;
    static final int SUBJECT_LIMIT = 512;
    private final AsChapterProperties config;
    private final RestClient identity;
    private final ObjectMapper json;

    public AsCallerClient(AsProperties as, AsChapterProperties config, ObjectMapper json) {
        this.config = config;
        this.json = json;
        this.identity = AsHttp.client(as.baseUrl(), IDENTITY_TIMEOUT);
    }

    static boolean validCode(String field) {
        return StringUtils.hasText(field) && field.length() <= CODE_LIMIT && field.equals(field.strip());
    }

    static boolean validSubject(String field) {
        return StringUtils.hasText(field) && field.length() <= SUBJECT_LIMIT;
    }

    boolean identityGatesConfirmed() {
        return config.identityConfirmed() && config.retentionAccepted()
                && config.tenantId() != null && validCode(config.providerCode());
    }

    String resolveSubject(AsClaims claims, String authorization) {
        if (!identityGatesConfirmed()) {
            throw new ChapterFailure(AS_NOT_CONFIGURED);
        }
        // Mirror AsAuthFilter: AS introspection already vouches for the token via active/tenantActive.
        // Opaque AS tokens may carry no expiry (expiresAt null); only a present, past expiry rejects.
        if (claims == null || !claims.active() || !config.tenantId().equals(claims.tenantId())
                || claims.userId() == null || !claims.tenantActive()
                || (claims.expiresAt() != null && !claims.expiresAt().isAfter(Instant.now()))) {
            throw new ChapterFailure(AS_NOT_AUTHORIZED);
        }
        JsonNode caller = AsHttp.send(identity.get().uri(ME)
                .header(HttpHeaders.AUTHORIZATION, authorization), json);
        String subject = caller.path("subject").textValue();
        if (!config.providerCode().equals(caller.path("providerCode").textValue()) || !validSubject(subject)) {
            throw new ChapterFailure(AS_NOT_AUTHORIZED);
        }
        return subject;
    }
}