package com.buukle.agent.insight.pack;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Loads and validates industry pack manifests from the classpath. */
@Slf4j
@Component
public class PackRegistry {

    private static final String PACK_LOCATION = "classpath*:packs/*/manifest.yaml";

    private final ResourcePatternResolver resourceResolver;
    private final ObjectMapper yamlMapper;
    private volatile Map<String, PackManifest> packs = Collections.emptyMap();

    public PackRegistry(ResourceLoader resourceLoader) {
        this.resourceResolver = new PathMatchingResourcePatternResolver(resourceLoader);
        this.yamlMapper = new ObjectMapper(new YAMLFactory());
        this.yamlMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    @PostConstruct
    public void load() {
        reload();
    }

    /** Re-reads every manifest. Exposed for tests and future hot-reload tooling. */
    public synchronized void reload() {
        Map<String, PackManifest> loaded = new LinkedHashMap<>();
        try {
            Resource[] resources = resourceResolver.getResources(PACK_LOCATION);
            for (Resource resource : resources) {
                try (InputStream input = resource.getInputStream()) {
                    PackManifest manifest = yamlMapper.readValue(input, PackManifest.class);
                    validate(manifest, resource.getDescription());
                    if (loaded.putIfAbsent(manifest.code(), manifest) != null) {
                        throw new PackValidationException("duplicate pack code: " + manifest.code());
                    }
                }
            }
        } catch (PackValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new PackValidationException("unable to load pack manifests: " + e.getMessage());
        }
        if (loaded.isEmpty()) {
            throw new PackValidationException("no pack manifests found at " + PACK_LOCATION);
        }
        packs = Collections.unmodifiableMap(loaded);
        log.info("Loaded {} industry pack(s): {}", packs.size(), packs.keySet());
    }

    public List<PackManifest> all() {
        return new ArrayList<>(packs.values());
    }

    public PackManifest get(String code) {
        return code == null ? null : packs.get(code);
    }

    public PackManifest require(String code) {
        PackManifest manifest = get(code);
        if (manifest == null) {
            throw new PackValidationException("unknown pack: " + code);
        }
        return manifest;
    }

    private void validate(PackManifest manifest, String source) {
        if (manifest == null) {
            throw new PackValidationException("empty manifest: " + source);
        }
        requireText(manifest.code(), "code", source);
        requireText(manifest.name(), "name", source);
        requireText(manifest.version(), "version", source);
        requireText(manifest.status(), "status", source);

        Set<String> objectCodes = uniqueCodes(manifest.objectTypes(),
                PackManifest.ObjectType::code, "object type", source);
        uniqueCodes(manifest.metrics(), PackManifest.Metric::code, "metric", source);
        uniqueCodes(manifest.rules(), PackManifest.Rule::code, "rule", source);
        uniqueCodes(manifest.scenarios(), PackManifest.Scenario::code, "scenario", source);
        uniqueCodes(manifest.reportTemplates(), PackManifest.ReportTemplate::code,
                "report template", source);
        uniqueCodes(manifest.pages(), PackManifest.Page::key, "page", source);

        for (PackManifest.Relation relation : manifest.relations()) {
            requireText(relation.code(), "relation.code", source);
            requireText(relation.from(), "relation.from", source);
            requireText(relation.to(), "relation.to", source);
            if (!objectCodes.contains(relation.from()) || !objectCodes.contains(relation.to())) {
                throw new PackValidationException("relation " + relation.code()
                        + " references an unknown object type");
            }
        }
        for (PackManifest.DatasetBinding dataset : manifest.datasets()) {
            requireText(dataset.objectType(), "dataset.objectType", source);
            requireText(dataset.sheetName(), "dataset.sheetName", source);
            if (!objectCodes.contains(dataset.objectType())) {
                throw new PackValidationException("dataset binding references an unknown object type: "
                        + dataset.objectType());
            }
        }
    }

    private static <T> Set<String> uniqueCodes(List<T> items, Function<T, String> code,
                                               String label, String source) {
        Set<String> codes = new LinkedHashSet<>();
        for (T item : items) {
            String value = code.apply(item);
            requireText(value, label + ".code", source);
            if (!codes.add(value)) {
                throw new PackValidationException("duplicate " + label + " code: " + value);
            }
        }
        return codes;
    }

    private static void requireText(String value, String field, String source) {
        if (value == null || value.isBlank()) {
            throw new PackValidationException("missing " + field + " in " + source);
        }
    }
}
