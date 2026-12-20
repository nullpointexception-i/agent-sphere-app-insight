package com.buukle.agent.insight.module.report.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_NOT_AUTHORIZED;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_TIMEOUT;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_UNAVAILABLE;

/** Shared HTTP plumbing for the AS open APIs; only stable failure codes escape. */
final class AsHttp {
    private AsHttp() { }

    static RestClient client(String url, Duration timeout) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(timeout);
        return RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    static JsonNode send(RestClient.RequestHeadersSpec<?> request, ObjectMapper json) {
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