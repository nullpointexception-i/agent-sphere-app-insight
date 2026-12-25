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

/** Loads the named ledger row filters declared by the operations-ledger pack. */
@Component
public class LedgerFilterRegistry {

    private static final String LOCATION = "packs/operations-ledger/filters.yaml";

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());
    private volatile Map<String, LedgerFilter> filters = Collections.emptyMap();

    @PostConstruct
    public void load() {
        try (InputStream input = new ClassPathResource(LOCATION).getInputStream()) {
            FilterFile file = yaml.readValue(input, FilterFile.class);
            Map<String, LedgerFilter> loaded = new LinkedHashMap<>();
            for (LedgerFilter filter : file.filters() == null ? List.<LedgerFilter>of() : file.filters()) {
                loaded.put(filter.code(), filter);
            }
            filters = Map.copyOf(loaded);
        } catch (Exception e) {
            throw new IllegalStateException("unable to load ledger filters: " + e.getMessage(), e);
        }
    }

    public LedgerFilter get(String code) {
        return code == null ? null : filters.get(code);
    }

    /** YAML wrapper for the filter list. */
    public record FilterFile(List<LedgerFilter> filters) {
    }
}
