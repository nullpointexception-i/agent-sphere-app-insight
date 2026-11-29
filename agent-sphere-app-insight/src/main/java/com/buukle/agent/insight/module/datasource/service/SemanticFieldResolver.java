package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Locale;

/** Resolves sheet headers through the active pack's semantic field aliases. */
@Service
public class SemanticFieldResolver {

    private final PackRegistry packRegistry;

    public SemanticFieldResolver(PackRegistry packRegistry) {
        this.packRegistry = packRegistry;
    }

    /** Resolves a header for one sheet; falls back to the built-in generic aliases. */
    public String resolve(String packCode, String sheetName, String label) {
        if (!StringUtils.hasText(label)) {
            return null;
        }
        if (!StringUtils.hasText(packCode)) {
            return SemanticFields.resolve(label);
        }
        PackManifest manifest = packRegistry.get(packCode);
        if (manifest == null) {
            return SemanticFields.resolve(label);
        }
        String objectType = objectType(manifest, sheetName);
        for (PackManifest.SemanticField field : manifest.semanticFields()) {
            if (StringUtils.hasText(field.objectType())
                    && !field.objectType().equals(objectType)) {
                continue;
            }
            if (matches(field, label)) {
                return field.code();
            }
        }
        return SemanticFields.resolve(label);
    }

    private static String objectType(PackManifest manifest, String sheetName) {
        if (!StringUtils.hasText(sheetName)) {
            return null;
        }
        return manifest.datasets().stream()
                .filter(binding -> sheetName.equals(binding.sheetName()))
                .map(PackManifest.DatasetBinding::objectType)
                .findFirst()
                .orElse(null);
    }

    private static boolean matches(PackManifest.SemanticField field, String label) {
        String normalized = label.trim();
        if (normalized.equalsIgnoreCase(field.label())) {
            return true;
        }
        return field.aliases().stream()
                .anyMatch(alias -> alias.trim().toLowerCase(Locale.ROOT)
                        .equals(normalized.toLowerCase(Locale.ROOT)));
    }
}
