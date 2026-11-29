package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Computes simple pack-declared row fields such as date comparisons. */
@Service
public class DerivedFieldService {

    private static final String PREFIX_CONSTANT = "constant(";
    private static final String PREFIX_DATE_LTE = "dateLte(";
    private static final String TRUE = "1";
    private static final String FALSE = "0";

    private final PackRegistry packRegistry;

    public DerivedFieldService(PackRegistry packRegistry) {
        this.packRegistry = packRegistry;
    }

    public List<String> codes(String packCode, String sheetName) {
        return fields(packCode, sheetName).stream()
                .map(PackManifest.DerivedField::code)
                .toList();
    }

    public void enrich(String packCode, String sheetName, Map<String, String> row) {
        for (PackManifest.DerivedField field : fields(packCode, sheetName)) {
            row.put(field.code(), evaluate(field.expression(), row));
        }
    }

    private List<PackManifest.DerivedField> fields(String packCode, String sheetName) {
        if (!StringUtils.hasText(packCode) || !StringUtils.hasText(sheetName)) {
            return List.of();
        }
        PackManifest manifest = packRegistry.get(packCode);
        if (manifest == null) {
            return List.of();
        }
        List<PackManifest.DerivedField> fields = new ArrayList<>();
        for (PackManifest.DerivedField field : manifest.derivedFields()) {
            if (sheetName.equals(field.sheetName())) {
                fields.add(field);
            }
        }
        return fields;
    }

    private static String evaluate(String expression, Map<String, String> row) {
        if (expression == null) {
            return FALSE;
        }
        String trimmed = expression.trim();
        if (trimmed.startsWith(PREFIX_CONSTANT) && trimmed.endsWith(")")) {
            return trimmed.substring(PREFIX_CONSTANT.length(), trimmed.length() - 1).trim();
        }
        if (trimmed.startsWith(PREFIX_DATE_LTE) && trimmed.endsWith(")")) {
            String args = trimmed.substring(PREFIX_DATE_LTE.length(), trimmed.length() - 1);
            String[] parts = args.split(",", 2);
            if (parts.length != 2) {
                return FALSE;
            }
            String left = normalizeDate(row.get(parts[0].trim()));
            String right = normalizeDate(row.get(parts[1].trim()));
            if (!StringUtils.hasText(left) || !StringUtils.hasText(right)) {
                return FALSE;
            }
            return left.compareTo(right) <= 0 ? TRUE : FALSE;
        }
        return FALSE;
    }

    private static String normalizeDate(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim().replace('/', '-');
    }
}
