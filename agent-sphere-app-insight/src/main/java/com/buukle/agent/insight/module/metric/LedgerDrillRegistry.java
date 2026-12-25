package com.buukle.agent.insight.module.metric;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loads the named ledger drill specs declared by the operations-ledger pack. */
@Component
public class LedgerDrillRegistry {

    private static final String LOCATION = "packs/operations-ledger/drills.yaml";

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());
    private volatile Map<String, LedgerDrillSpec> drills = Collections.emptyMap();

    @PostConstruct
    public void load() {
        try (InputStream input = new ClassPathResource(LOCATION).getInputStream()) {
            DrillFile file = yaml.readValue(input, DrillFile.class);
            Map<String, LedgerDrillSpec> loaded = new LinkedHashMap<>();
            for (LedgerDrillSpec spec : file.drills() == null ? List.<LedgerDrillSpec>of() : file.drills()) {
                loaded.put(spec.key(), spec);
            }
            drills = Map.copyOf(loaded);
        } catch (Exception e) {
            throw new IllegalStateException("unable to load ledger drills: " + e.getMessage(), e);
        }
    }

    public LedgerDrillSpec get(String key) {
        return key == null ? null : drills.get(key);
    }

    public Map<String, LedgerDrillSpec> all() {
        return drills;
    }

    /** YAML wrapper for the drill list. */
    public record DrillFile(List<LedgerDrillSpec> drills) {
    }
}
