package com.buukle.agent.insight.security;

import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Validates opaque AS tokens through the introspection endpoint and caches the claims. */
public final class AsIntrospectClient implements AsIntrospectPort {

    private static final String INTROSPECT_PATH = "/api/v1/auth/introspect";
    private static final String SERVICE_ID = "insight";
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private static final String SERVICE_HEADER = "X-AS-Service";
    private static final String SERVICE_TOKEN_HEADER = "X-AS-Service-Token";
    private static final String TIMESTAMP_HEADER = "X-AS-Ts";
    private static final String SIGNATURE_HEADER = "X-AS-Signature";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final IntrospectCache cache;
    private final String serviceToken;
    private final String hmacSecret;

    public AsIntrospectClient(String baseUrl, String serviceToken, String hmacSecret,
                              IntrospectCache cache, ObjectMapper objectMapper) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
        this.objectMapper = objectMapper;
        this.cache = cache;
        this.serviceToken = serviceToken == null ? "" : serviceToken;
        this.hmacSecret = hmacSecret == null ? "" : hmacSecret;
    }

    @Override
    public AsClaims introspect(String token) {
        if (!StringUtils.hasText(token)) {
            return null;
        }
        String tokenHash = sha256(token);
        AsClaims cached = cache.get(tokenHash);
        if (cached != null) {
            return cached;
        }

        long timestamp = Instant.now().getEpochSecond();
        String signature = hmac(tokenHash + ":" + timestamp);
        try {
            String body = restClient.post()
                    .uri(INTROSPECT_PATH)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header(SERVICE_HEADER, SERVICE_ID)
                    .header(SERVICE_TOKEN_HEADER, serviceToken)
                    .header(TIMESTAMP_HEADER, Long.toString(timestamp))
                    .header(SIGNATURE_HEADER, signature)
                    .retrieve()
                    .body(String.class);
            if (!StringUtils.hasText(body)) {
                throw new IntrospectUnavailableException("empty introspection response");
            }
            AsClaims claims = objectMapper.readValue(body, AsClaims.class);
            cache.put(tokenHash, claims);
            return claims;
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 401 || status == 403) {
                return null;
            }
            throw new IntrospectUnavailableException("introspection failed: HTTP " + status, e);
        } catch (IntrospectUnavailableException e) {
            throw e;
        } catch (Exception e) {
            throw new IntrospectUnavailableException("introspection failed", e);
        }
    }

    private String hmac(String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(hmacSecret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return Base64.getEncoder().encodeToString(
                    mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC initialization failed", e);
        }
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
