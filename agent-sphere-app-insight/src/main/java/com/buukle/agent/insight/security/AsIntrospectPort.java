package com.buukle.agent.insight.security;

import com.buukle.agent.insight.security.dto.AsClaims;

/** Resolves an AgentSphere opaque token into identity claims. */
public interface AsIntrospectPort {

    /**
     * @return claims when the token is valid, or {@code null} when AS rejects the token.
     * @throws IntrospectUnavailableException when AS cannot be reached or returns 5xx.
     */
    AsClaims introspect(String token);
}
