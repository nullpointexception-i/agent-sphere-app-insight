package com.buukle.agent.insight.module.metric.service;

import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.metric.LedgerDrillRegistry;
import com.buukle.agent.insight.module.metric.LedgerDrillSpec;
import com.buukle.agent.insight.module.metric.LedgerFilter;
import com.buukle.agent.insight.module.metric.LedgerFilterRegistry;
import com.buukle.agent.insight.module.metric.dto.LedgerDrillVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resolves a named drill into projected source rows for the selected business month. */
@Service
public class LedgerDrillService {

    private final LedgerRowMapper rows;
    private final LedgerDrillRegistry drills;
    private final LedgerFilterRegistry filters;
    private final ObjectMapper json;

    public LedgerDrillService(LedgerRowMapper rows, LedgerDrillRegistry drills,
                              LedgerFilterRegistry filters, ObjectMapper json) {
        this.rows = rows;
        this.drills = drills;
        this.filters = filters;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public LedgerDrillVO drill(Long tenantId, String key, String period) {
        if (tenantId == null || !StringUtils.hasText(key) || !StringUtils.hasText(period)) {
            throw new IllegalArgumentException("tenant, drill key and period are required");
        }
        LedgerDrillSpec spec = drills.get(key);
        if (spec == null) {
            throw new IllegalArgumentException("unknown drill: " + key);
        }
        String filterColumn;
        String filterOp;
        String filterValue;
        if (StringUtils.hasText(spec.filterColumn())) {
            filterColumn = spec.filterColumn();
            filterOp = StringUtils.hasText(spec.filterOp()) ? spec.filterOp() : "EQ";
            filterValue = spec.filterValue();
        } else {
            LedgerFilter filter = filters.get(spec.filter());
            filterColumn = filter == null ? null : filter.column();
            filterOp = filter == null ? null : filter.op();
            filterValue = filter == null ? null : filter.value();
        }
        String month = spec.monthOffset() == null || spec.monthOffset() == 0
                ? period : YearMonth.parse(period).plusMonths(spec.monthOffset()).toString();
        List<String> raw = new ArrayList<>(fetchRows(tenantId, spec, month,
                filterColumn, filterOp, filterValue));
        if (spec.priorMonth()) {
            String prior = YearMonth.parse(month).minusMonths(1).toString();
            raw.addAll(fetchRows(tenantId, spec, prior, filterColumn, filterOp, filterValue));
        }
        List<Map<String, String>> projected = new ArrayList<>();
        for (String text : raw) {
            Map<String, String> data = parse(text);
            projected.add(project(data, spec.columns()));
        }
        List<String> columns = spec.columns().isEmpty()
                ? projected.isEmpty() ? List.of() : new ArrayList<>(projected.get(0).keySet())
                : spec.columns();
        return new LedgerDrillVO(key, spec.title(), spec.formula(), columns, projected, projected.size());
    }

    private List<String> fetchRows(Long tenantId, LedgerDrillSpec spec, String period,
                                   String filterColumn, String filterOp, String filterValue) {
        if (StringUtils.hasText(spec.joinSheet())) {
            return rows.drillRowsJoined(tenantId, spec.sheet(), spec.monthColumn(), period,
                    filterColumn, filterOp, filterValue, spec.joinSheet(), spec.joinOn(),
                    spec.joinFilterColumn(), spec.joinFilterValue());
        }
        return rows.drillRows(tenantId, spec.sheet(), spec.monthColumn(), period,
                filterColumn, filterOp, filterValue);
    }

    private Map<String, String> parse(String text) {
        try {
            return json.readValue(text, new TypeReference<Map<String, String>>() {});
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private static Map<String, String> project(Map<String, String> data, List<String> columns) {
        if (columns.isEmpty()) {
            return data;
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String column : columns) {
            out.put(column, data.getOrDefault(column, ""));
        }
        return out;
    }
}
