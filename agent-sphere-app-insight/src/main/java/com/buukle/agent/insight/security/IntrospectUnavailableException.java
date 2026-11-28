package com.buukle.agent.insight.security;

/** AS introspection is unreachable or unhealthy; callers must fail closed. */
public class IntrospectUnavailableException extends RuntimeException {

    public IntrospectUnavailableException(String message) {
        super(message);
    }

    public IntrospectUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
