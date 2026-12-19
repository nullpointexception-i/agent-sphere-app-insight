package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.config.AsChapterProperties;
import com.buukle.agent.insight.config.AsOutlineProperties;
import com.buukle.agent.insight.config.AsProperties;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_EMPTY_BODY;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_NOT_AUTHORIZED;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_NOT_CONFIGURED;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_TIMEOUT;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_UNAVAILABLE;

/** External completions authenticates by SSO code + subject + business type, not the Insight user id. */
@Component
public class AsChapterClient {
    private static final String ME = "/api/v1/sso/me";
    private static final String COMPLETIONS = "/api/v1/api/completions";
    private static final Duration IDENTITY_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration MAX_TIMEOUT = Duration.ofSeconds(90);
    private static final int CODE_LIMIT = 64;
    private static final int SUBJECT_LIMIT = 512;
    private static final int GRANT_SECONDS = 120;
    private final AsChapterProperties config;
    private final AsOutlineProperties outline;
    private final RestClient identity;
    private final RestClient completions;
    private final ObjectMapper json;
    private final Map<Long, Grant> grants = new ConcurrentHashMap<>();

    public AsChapterClient(AsProperties as, AsChapterProperties config, AsOutlineProperties outline, ObjectMapper json) {
        this.config = config;
        this.outline = outline;
        this.json = json;
        this.identity = client(as.baseUrl(), IDENTITY_TIMEOUT);
        this.completions = client(as.baseUrl(), validTimeout() ? config.timeout() : MAX_TIMEOUT);
    }

    private static RestClient client(String url, Duration timeout) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(timeout);
        return RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    private boolean validTimeout() {
        return config.timeout().isPositive() && config.timeout().compareTo(MAX_TIMEOUT) <= 0;
    }

    private static boolean valid(String field, int limit) {
        return StringUtils.hasText(field) && field.length() <= limit;
    }

    Grant authorize(AsClaims claims, String authorization) {
        return authorize(claims, authorization, config.businessType());
    }

    // A preview finishes in this request. It must not bind or consume a queued chapter's grant.
    String suggest(AsClaims claims, String authorization, Object input) {
        String type = outline.businessType();
        if (!outline.noRetentionConfirmed() || !valid(type, CODE_LIMIT) || !type.equals(type.strip())
                || type.equalsIgnoreCase(config.businessType())) {
            throw new ChapterFailure(AS_NOT_CONFIGURED);
        }
        Grant grant = authorize(claims, authorization, type);
        return complete(grant, claims.tenantId(), claims.userId(), type, input);
    }

    private Grant authorize(AsClaims claims, String authorization, String businessType) {
        if (!config.noRetentionConfirmed() || !config.identityConfirmed() || !validTimeout()
                || config.tenantId() == null || !valid(config.providerCode(), CODE_LIMIT)
                || !valid(businessType, CODE_LIMIT)) {
            throw new ChapterFailure(AS_NOT_CONFIGURED);
        }
        if (!config.tenantId().equals(claims.tenantId()) || claims.userId() == null || claims.expiresAt() == null
                || !claims.expiresAt().isAfter(Instant.now()) || !AsClaims.TENANT_STATUS_ACTIVE.equals(claims.tenantStatus())) {
            throw new ChapterFailure(AS_NOT_AUTHORIZED);
        }
        JsonNode caller = send(identity.get().uri(ME).header(HttpHeaders.AUTHORIZATION, authorization));
        String subject = caller.path("subject").textValue();
        if (!config.providerCode().equals(caller.path("providerCode").textValue()) || !valid(subject, SUBJECT_LIMIT)) {
            throw new ChapterFailure(AS_NOT_AUTHORIZED);
        }
        Instant limit = Instant.now().plusSeconds(GRANT_SECONDS);
        return new Grant(claims.tenantId(), claims.userId(), subject,
                claims.expiresAt().isBefore(limit) ? claims.expiresAt() : limit);
    }

    // One use, memory only. A restart, different worker or expired grant must fail closed.
    record Grant(Long tenantId, Long userId, String subject, Instant expiresAt) { }

    void bind(Long reportId, Grant grant) {
        grants.put(reportId, grant);
    }

    @Scheduled(fixedDelay = 60000)
    void expire() {
        grants.values().removeIf(grant -> !grant.expiresAt().isAfter(Instant.now()));
    }

    String complete(Long reportId, Long tenantId, Long userId, Object input) {
        ChapterResponse response = completeAll(reportId, tenantId, userId, List.of(input)).getFirst();
        if (response.failed()) throw ChapterFailure.fromCode(response.error());
        return response.content();
    }

    record ChapterResponse(String content, String error) {
        static ChapterResponse success(String content) {
            return new ChapterResponse(content, null);
        }

        static ChapterResponse failure(String error) {
            return new ChapterResponse(null, error);
        }

        boolean failed() {
            return error != null;
        }
    }

    /** Complete all chapters while reporting each response as soon as it returns. */
    List<ChapterResponse> completeAll(Long reportId, Long tenantId, Long userId, List<?> inputs) {
        return completeAll(reportId, tenantId, userId, inputs, (index, response) -> { });
    }

    List<ChapterResponse> completeAll(Long reportId, Long tenantId, Long userId, List<?> inputs,
                                      java.util.function.BiConsumer<Integer, ChapterResponse> observer) {
        Grant grant = grants.remove(reportId);
        if (inputs == null || inputs.isEmpty()) {
            throw new ChapterFailure(AS_EMPTY_BODY);
        }
        List<ChapterResponse> responses = new ArrayList<>();
        for (int index = 0; index < inputs.size(); index++) {
            ChapterResponse response;
            try {
                response = ChapterResponse.success(complete(grant, tenantId, userId, config.businessType(),
                        inputs.get(index)));
            } catch (ChapterFailure failure) {
                response = ChapterResponse.failure(failure.getMessage());
            }
            responses.add(response);
            observer.accept(index, response);
        }
        return List.copyOf(responses);
    }

    private String complete(Grant grant, Long tenantId, Long userId, String businessType, Object input) {
        if (grant == null || !grant.tenantId().equals(tenantId) || !grant.userId().equals(userId)
                || !grant.expiresAt().isAfter(Instant.now())) {
            throw new ChapterFailure(AS_NOT_AUTHORIZED);
        }
        JsonNode response = send(completions.post().uri(COMPLETIONS).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", config.providerCode(), "subject", grant.subject(),
                        "businessType", businessType, "input", input)));
        String content = response.path("content").textValue();
        if (!StringUtils.hasText(content)) throw new ChapterFailure(AS_EMPTY_BODY);
        return content;
    }

    private JsonNode send(RestClient.RequestHeadersSpec<?> request) {
        try {
            byte[] body = request.retrieve().body(byte[].class);
            return body == null ? json.nullNode() : json.readTree(body);
        } catch (RestClientResponseException e) {
            throw new ChapterFailure(switch (e.getStatusCode().value()) {
                case 401, 403 -> AS_NOT_AUTHORIZED;
                case 408, 504 -> AS_TIMEOUT;
                default -> AS_UNAVAILABLE;
            });
        } catch (ResourceAccessException e) {
            throw new ChapterFailure(e.getCause() instanceof HttpTimeoutException
                    || e.getCause() instanceof java.net.SocketTimeoutException ? AS_TIMEOUT : AS_UNAVAILABLE);
        } catch (RestClientException | java.io.IOException e) {
            throw new ChapterFailure(AS_UNAVAILABLE);
        }
    }
}
