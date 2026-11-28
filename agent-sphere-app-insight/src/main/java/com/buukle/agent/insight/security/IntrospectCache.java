package com.buukle.agent.insight.security;

import com.buukle.agent.insight.security.dto.AsClaims;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/** Short-lived token cache; a revoked token is honoured after the TTL at the latest. */
public final class IntrospectCache {

    private record Entry(AsClaims claims, Instant expiresAt) {
    }

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final long ttlSeconds;

    public IntrospectCache(long ttlSeconds) {
        this.ttlSeconds = Math.max(0, ttlSeconds);
    }

    public AsClaims get(String tokenHash) {
        Entry entry = entries.get(tokenHash);
        if (entry == null) {
            return null;
        }
        if (entry.expiresAt().isBefore(Instant.now())) {
            entries.remove(tokenHash, entry);
            return null;
        }
        return entry.claims();
    }

    public void put(String tokenHash, AsClaims claims) {
        if (ttlSeconds == 0) {
            return;
        }
        entries.put(tokenHash, new Entry(claims, Instant.now().plusSeconds(ttlSeconds)));
    }

    public void clear() {
        entries.clear();
    }
}
