package com.buukle.agent.insight.pack;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackRegistryTest {

    private PackRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
    }

    @Test
    void loadsManufacturingManifest() {
        PackManifest manifest = registry.require("manufacturing");

        assertEquals("1.0.0", manifest.version());
        assertTrue(manifest.metrics().size() >= 15);
        assertEquals(9, manifest.rules().size());
        assertTrue(manifest.pages().size() >= 24);
        assertNotNull(manifest.metrics().stream()
                .filter(metric -> "REV".equals(metric.code()))
                .findFirst()
                .orElse(null));
        assertNotNull(manifest.rules().stream()
                .filter(rule -> "D01".equals(rule.code()))
                .findFirst()
                .orElse(null));
    }

    @Test
    void loadsRetailSmokePackWithoutCoreChanges() {
        PackManifest manifest = registry.require("retail");

        assertEquals("retail", manifest.code());
        assertEquals(1, manifest.rules().size());
        assertEquals(3, manifest.metrics().size());
        assertTrue(manifest.pages().stream()
                .anyMatch(page -> "retail_home".equals(page.key())));
    }
}
