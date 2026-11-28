package com.buukle.agent.insight.mcp;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/** Verifies the AS service token, user/tenant headers, time window, and HMAC signature. */
@Service
public class McpAuthService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final long MAX_SKEW_SECONDS = 60;

    private final McpProperties properties;

    public McpAuthService(McpProperties properties) {
        this.properties = properties;
    }

    public McpIdentity authenticate(HttpServletRequest request) {
        String token = request.getHeader(McpHeaders.SERVICE_TOKEN);
        if (!StringUtils.hasText(properties.serviceToken())
                || !constantTimeEquals(properties.serviceToken(), token)) {
            throw new McpAuthException("invalid service token");
        }
        String tenant = request.getHeader(McpHeaders.TENANT);
        String username = request.getHeader(McpHeaders.USER);
        if (!StringUtils.hasText(tenant) || !StringUtils.hasText(username)) {
            throw new McpAuthException("missing identity headers");
        }
        McpIdentity identity = identity(tenant, username);
        if (!properties.requireSignature()) {
            return identity;
        }
        String timestamp = request.getHeader(McpHeaders.TIMESTAMP);
        String signature = request.getHeader(McpHeaders.SIGNATURE);
        if (!StringUtils.hasText(timestamp) || !StringUtils.hasText(signature)) {
            throw new McpAuthException("missing signature headers");
        }
        long ts;
        try {
            ts = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            throw new McpAuthException("invalid timestamp");
        }
        if (Math.abs(Instant.now().getEpochSecond() - ts) > MAX_SKEW_SECONDS) {
            throw new McpAuthException("timestamp out of window");
        }
        String expected = hmac(tenant.trim() + ":" + username.trim() + ":" + ts);
        if (!constantTimeEquals(expected, signature.trim())) {
            throw new McpAuthException("invalid signature");
        }
        return identity;
    }

    private static McpIdentity identity(String tenant, String username) {
        try {
            return new McpIdentity(Long.parseLong(tenant.trim()), username.trim());
        } catch (NumberFormatException e) {
            throw new McpAuthException("invalid tenant");
        }
    }

    private String hmac(String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(
                    properties.hmacSecret().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return Base64.getEncoder().encodeToString(
                    mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new McpAuthException("hmac unavailable");
        }
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    /** Tenant and user resolved from signed headers. */
    public record McpIdentity(Long tenantId, String username) {
    }

    /** Raised when an MCP call cannot be authenticated. */
    public static class McpAuthException extends RuntimeException {
        public McpAuthException(String message) {
            super(message);
        }
    }
}
