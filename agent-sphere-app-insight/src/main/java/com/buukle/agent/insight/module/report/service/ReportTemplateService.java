package com.buukle.agent.insight.module.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.service.SalesGroupingService;
import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
import com.buukle.agent.insight.module.report.dto.ReportSections;
import com.buukle.agent.insight.module.report.dto.SalesRanking;
import com.buukle.agent.insight.module.report.dto.ReportTemplateCreateDTO;
import com.buukle.agent.insight.module.report.dto.ReportTemplateDiffVO;
import com.buukle.agent.insight.module.report.dto.ReportTemplateVO;
import com.buukle.agent.insight.module.report.entity.ReportTemplate;
import com.buukle.agent.insight.module.report.mapper.ReportTemplateMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Manages reusable report templates and their immutable published versions. */
@Service
public class ReportTemplateService {

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String DEFAULT_SCOPE = ReportPerspectiveCatalog.ENTERPRISE_SCOPE;
    private static final String LEGACY_PERSPECTIVE = "LEGACY";
    private static final String SALES_RANKINGS = "salesRankings";
    private static final String COST_RANKINGS = "costRankings";
    private static final String EXPENSE_RANKINGS = "expenseRankings";
    private static final int FIRST_VERSION = 1;
    private static final int LIST_LIMIT = 100;

    private final ReportTemplateMapper templateMapper;
    private final ObjectMapper objectMapper;

    public ReportTemplateService(ReportTemplateMapper templateMapper, ObjectMapper objectMapper) {
        this.templateMapper = templateMapper;
        this.objectMapper = objectMapper;
    }

    public List<ReportTemplateVO> list(Long tenantId) {
        return list(tenantId, null);
    }

    public List<ReportTemplateVO> list(Long tenantId, String perspective) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        String requestedPerspective = normalizePerspectiveFilter(perspective);
        return latestTemplates(tenantId).stream()
                .filter(template -> !LEGACY_PERSPECTIVE.equals(templatePerspective(template)))
                .filter(template -> requestedPerspective == null
                        || requestedPerspective.equals(templatePerspective(template)))
                .sorted(Comparator.comparing(ReportTemplate::getId,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(LIST_LIMIT)
                .map(this::toVO)
                .toList();
    }

    public ReportTemplateVO get(Long id, Long tenantId) {
        return toVO(require(id, tenantId));
    }

    public List<ReportTemplateVO> versions(Long id, Long tenantId) {
        ReportTemplate current = require(id, tenantId);
        String templateKey = current.getTemplateKey();
        if (!StringUtils.hasText(templateKey)) {
            return List.of(toVO(current));
        }
        List<ReportTemplate> versions = templateMapper.selectList(Wrappers.<ReportTemplate>lambdaQuery()
                .eq(ReportTemplate::getTenantId, tenantId)
                .eq(ReportTemplate::getTemplateKey, templateKey)
                .eq(ReportTemplate::getDeleteFlag, false)
                .orderByDesc(ReportTemplate::getVersion)
                .orderByDesc(ReportTemplate::getId));
        if (versions == null) {
            return Collections.emptyList();
        }
        return versions.stream().map(this::toVO).toList();
    }

    @Transactional
    public ReportTemplateVO create(ReportTemplateCreateDTO request, Long tenantId,
                                   Long userId, String username) {
        if (request == null || tenantId == null) {
            throw new IllegalArgumentException("name and tenant are required");
        }
        TemplateDraft draft = draft(request, null);
        ensureUniqueName(tenantId, draft, null);
        ReportTemplate template = new ReportTemplate();
        template.setTenantId(tenantId);
        template.setTemplateKey(UUID.randomUUID().toString());
        applyDraft(template, draft);
        template.setStatus(STATUS_DRAFT);
        template.setVersion(FIRST_VERSION);
        template.setRemark(request.remark());
        template.setCreatedBy(userId);
        template.setCreatedByName(username);
        template.setCreatedAt(LocalDateTime.now());
        templateMapper.insert(template);
        return toVO(template);
    }

    @Transactional
    public ReportTemplateVO update(Long id, ReportTemplateCreateDTO request, Long tenantId,
                                   Long userId, String username) {
        ReportTemplate current = require(id, tenantId);
        checkExpectedVersion(current, request, tenantId);
        TemplateDraft draft = draft(request, current.getPerspective());
        ensureUniqueName(tenantId, draft, current.getTemplateKey());

        ReportTemplate next = new ReportTemplate();
        next.setTenantId(tenantId);
        next.setTemplateKey(current.getTemplateKey());
        applyDraft(next, draft);
        next.setStatus(STATUS_DRAFT);
        next.setVersion(nextVersion(current));
        next.setRemark(request.remark());
        next.setCreatedBy(userId);
        next.setCreatedByName(username);
        next.setCreatedAt(LocalDateTime.now());
        templateMapper.insert(next);
        return toVO(next);
    }

    @Transactional
    public ReportTemplateVO saveAs(Long id, ReportTemplateCreateDTO request, Long tenantId,
                                   Long userId, String username) {
        ReportTemplate source = require(id, tenantId);
        String sourcePerspective = source.getPerspective();
        TemplateDraft draft = draft(request, sourcePerspective);
        ensureUniqueName(tenantId, draft, null);
        return create(requestWithDraft(request, draft), tenantId, userId, username);
    }

    public ReportTemplateDiffVO previewUpdate(Long id, ReportTemplateCreateDTO request, Long tenantId) {
        ReportTemplate current = require(id, tenantId);
        checkExpectedVersion(current, request, tenantId);
        TemplateDraft draft = draft(request, current.getPerspective());
        List<String> oldSections = sections(current);
        List<String> added = draft.sections().stream()
                .filter(section -> !oldSections.contains(section)).toList();
        List<String> removed = oldSections.stream()
                .filter(section -> !draft.sections().contains(section)).toList();
        Map<String, String> changedTitles = changedTitles(current, draft.sectionTitles());
        Map<String, Object> changedParams = changedParams(current, draft.displayParams());
        boolean orderChanged = added.isEmpty() && removed.isEmpty()
                && !oldSections.equals(draft.sections());
        return new ReportTemplateDiffVO(id, current.getTemplateKey(), current.getVersion(),
                nextVersion(current), current.getName(), draft.name(), added, removed,
                orderChanged, changedTitles, changedParams);
    }

    @Transactional
    public ReportTemplateVO publish(Long id, Long tenantId) {
        ReportTemplate template = require(id, tenantId);
        template.setStatus(STATUS_PUBLISHED);
        template.setUpdatedAt(LocalDateTime.now());
        templateMapper.updateById(template);
        return toVO(template);
    }

    /** Returns a template version after applying tenant filtering. */
    public ReportTemplate requireTemplate(Long id, Long tenantId) {
        return require(id, tenantId);
    }

    public List<String> sections(ReportTemplate template) {
        if (template == null || !StringUtils.hasText(template.getSections())) {
            return ReportSections.ALL;
        }
        try {
            List<String> parsed = objectMapper.readValue(template.getSections(),
                    new TypeReference<List<String>>() {
                    });
            return ReportSections.normalize(parsed);
        } catch (Exception e) {
            return ReportSections.ALL;
        }
    }

    public Map<String, String> sectionTitles(ReportTemplate template) {
        return readMap(template == null ? null : template.getSectionTitles(),
                new TypeReference<Map<String, String>>() {
                });
    }

    public Map<String, Object> displayParams(ReportTemplate template) {
        return readMap(template == null ? null : template.getDisplayParams(),
                new TypeReference<Map<String, Object>>() {
                });
    }

    private List<ReportTemplate> latestTemplates(Long tenantId) {
        List<ReportTemplate> rows = templateMapper.selectList(Wrappers.<ReportTemplate>lambdaQuery()
                .eq(ReportTemplate::getTenantId, tenantId)
                .eq(ReportTemplate::getDeleteFlag, false)
                .orderByDesc(ReportTemplate::getVersion)
                .orderByDesc(ReportTemplate::getId));
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, ReportTemplate> latest = new LinkedHashMap<>();
        for (ReportTemplate row : rows) {
            // V55 backfilled every legacy row with 'legacy-' || id; inserts always set a key.
            String key = row.getTemplateKey();
            ReportTemplate previous = latest.get(key);
            if (previous == null || newer(row, previous)) {
                latest.put(key, row);
            }
        }
        return new ArrayList<>(latest.values());
    }

    private static boolean newer(ReportTemplate left, ReportTemplate right) {
        int leftVersion = left.getVersion() == null ? 0 : left.getVersion();
        int rightVersion = right.getVersion() == null ? 0 : right.getVersion();
        if (leftVersion != rightVersion) {
            return leftVersion > rightVersion;
        }
        Long leftId = left.getId();
        Long rightId = right.getId();
        return leftId != null && (rightId == null || leftId > rightId);
    }

    private TemplateDraft draft(ReportTemplateCreateDTO request, String fallbackPerspective) {
        if (request == null || !StringUtils.hasText(request.name())) {
            throw new IllegalArgumentException("name is required");
        }
        String name = request.name().trim();
        String perspective = StringUtils.hasText(request.perspective())
                ? request.perspective().trim().toUpperCase() : fallbackPerspective;
        String scope = StringUtils.hasText(request.scope())
                ? request.scope().trim().toUpperCase() : DEFAULT_SCOPE;
        List<String> normalizedSections = normalizeSections(request.sections());
        Map<String, String> titles = normalizeTitles(request.sectionTitles(), normalizedSections);
        Map<String, Object> params = normalizeParams(request.displayParams());
        if (params.containsKey(SALES_RANKINGS)) {
            if (!ReportPerspectiveCatalog.SALES.equals(perspective) || !(params.get(SALES_RANKINGS) instanceof List<?>)) {
                throw new IllegalArgumentException("sales ranking rules require a sales template");
            }
            List<SalesRanking> rules = objectMapper.convertValue(params.get(SALES_RANKINGS), new TypeReference<>() {});
            // A reusable template has no month. Recheck actual field availability on confirmation and submission.
            SalesRanking.validate(rules, SalesGroupingService.DIMENSIONS);
        }
        if (params.containsKey(COST_RANKINGS) || params.containsKey(EXPENSE_RANKINGS)) {
            if (!ReportPerspectiveCatalog.MANUFACTURING.equals(perspective)
                    && !ReportPerspectiveCatalog.ENTERPRISE.equals(perspective)) {
                throw new IllegalArgumentException("cost rankings require a manufacturing or enterprise template");
            }
            if (params.containsKey(COST_RANKINGS)) {
                List<CostRanking> rules = objectMapper.convertValue(params.get(COST_RANKINGS), new TypeReference<>() {});
                CostRanking.validate(rules, CostRanking.DIMENSIONS);
            }
            if (params.containsKey(EXPENSE_RANKINGS)) {
                List<ExpenseRanking> rules = objectMapper.convertValue(params.get(EXPENSE_RANKINGS), new TypeReference<>() {});
                ExpenseRanking.validate(rules, List.of(ExpenseRanking.EXPENSE_CATEGORY));
            }
        }
        if (StringUtils.hasText(perspective) && !LEGACY_PERSPECTIVE.equals(perspective)) {
            var definition = ReportPerspectiveCatalog.require(perspective);
            if (!DEFAULT_SCOPE.equals(scope)) {
                throw new IllegalArgumentException("monthly report templates must use enterprise scope");
            }
            Set<String> allowed = new HashSet<>(definition.sections());
            if (normalizedSections.stream().anyMatch(section -> !allowed.contains(section))) {
                throw new IllegalArgumentException("sections do not belong to the selected perspective");
            }
        }
        return new TemplateDraft(name, perspective, scope, normalizedSections, titles, params);
    }

    private static List<String> normalizeSections(List<String> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new IllegalArgumentException("at least one report section is required");
        }
        List<String> normalized = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String section : requested) {
            if (!StringUtils.hasText(section)) {
                throw new IllegalArgumentException("at least one report section is required");
            }
            String code = section.trim().toUpperCase();
            if (!seen.add(code)) {
                throw new IllegalArgumentException("report sections must be distinct");
            }
            normalized.add(code);
        }
        return List.copyOf(normalized);
    }

    private static Map<String, String> normalizeTitles(Map<String, String> requested,
                                                         List<String> sections) {
        if (requested == null || requested.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : requested.entrySet()) {
            if (!StringUtils.hasText(entry.getKey()) || !sections.contains(entry.getKey().trim().toUpperCase())) {
                throw new IllegalArgumentException("section title does not belong to the selected sections");
            }
            if (!StringUtils.hasText(entry.getValue())) {
                throw new IllegalArgumentException("section title is required");
            }
            normalized.put(entry.getKey().trim().toUpperCase(), entry.getValue().trim());
        }
        return Collections.unmodifiableMap(normalized);
    }

    private static Map<String, Object> normalizeParams(Map<String, Object> requested) {
        if (requested == null || requested.isEmpty()) {
            return Collections.emptyMap();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(requested));
    }

    private void ensureUniqueName(Long tenantId, TemplateDraft draft, String currentKey) {
        boolean duplicate = latestTemplates(tenantId).stream()
                .filter(template -> !Objects.equals(template.getTemplateKey(), currentKey))
                .anyMatch(template -> templatePerspective(template).equals(draftPerspective(draft))
                        && template.getName() != null
                        && template.getName().trim().equalsIgnoreCase(draft.name()));
        if (duplicate) {
            throw new IllegalArgumentException("template name already exists in this perspective");
        }
    }

    private static String draftPerspective(TemplateDraft draft) {
        return StringUtils.hasText(draft.perspective()) ? draft.perspective() : LEGACY_PERSPECTIVE;
    }

    private static String templatePerspective(ReportTemplate template) {
        return StringUtils.hasText(template.getPerspective())
                ? template.getPerspective().trim().toUpperCase() : LEGACY_PERSPECTIVE;
    }

    private static String normalizePerspectiveFilter(String perspective) {
        return StringUtils.hasText(perspective) ? perspective.trim().toUpperCase() : null;
    }

    private void checkExpectedVersion(ReportTemplate current, ReportTemplateCreateDTO request,
                                      Long tenantId) {
        if (request == null || request.expectedVersion() == null) {
            throw new IllegalArgumentException("expected template version is required");
        }
        Integer latestVersion = latestVersion(current, tenantId);
        if (!request.expectedVersion().equals(current.getVersion())
                || !request.expectedVersion().equals(latestVersion)) {
            throw new IllegalArgumentException("template version conflict; reload the latest version");
        }
    }

    private Integer latestVersion(ReportTemplate current, Long tenantId) {
        String key = current.getTemplateKey();
        if (!StringUtils.hasText(key)) {
            return current.getVersion();
        }
        List<ReportTemplate> rows = templateMapper.selectList(Wrappers.<ReportTemplate>lambdaQuery()
                .eq(ReportTemplate::getTenantId, tenantId)
                .eq(ReportTemplate::getTemplateKey, key)
                .eq(ReportTemplate::getDeleteFlag, false)
                .orderByDesc(ReportTemplate::getVersion)
                .last("LIMIT 1"));
        if (rows == null || rows.isEmpty() || rows.get(0) == null) {
            return current.getVersion();
        }
        return rows.get(0).getVersion();
    }

    private static int nextVersion(ReportTemplate current) {
        return (current.getVersion() == null ? FIRST_VERSION : current.getVersion()) + 1;
    }

    private void applyDraft(ReportTemplate template, TemplateDraft draft) {
        template.setName(draft.name());
        template.setPerspective(draft.perspective());
        template.setScope(draft.scope());
        template.setSections(writeJson(draft.sections(), "unable to serialize report sections"));
        template.setSectionTitles(writeJson(draft.sectionTitles(), "unable to serialize section titles"));
        template.setDisplayParams(writeJson(draft.displayParams(), "unable to serialize display parameters"));
    }

    private ReportTemplateCreateDTO requestWithDraft(ReportTemplateCreateDTO request, TemplateDraft draft) {
        return new ReportTemplateCreateDTO(draft.name(), draft.perspective(), draft.scope(),
                draft.sections(), draft.sectionTitles(), draft.displayParams(), request.remark(), null);
    }

    private Map<String, String> changedTitles(ReportTemplate current, Map<String, String> proposed) {
        Map<String, String> old = sectionTitles(current);
        Map<String, String> changed = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : proposed.entrySet()) {
            String oldValue = old.get(entry.getKey());
            if (!entry.getValue().equals(oldValue)) {
                changed.put(entry.getKey(), entry.getValue());
            }
        }
        return Collections.unmodifiableMap(changed);
    }

    private Map<String, Object> changedParams(ReportTemplate current, Map<String, Object> proposed) {
        Map<String, Object> old = displayParams(current);
        Map<String, Object> changed = new LinkedHashMap<>();
        Set<String> keys = new HashSet<>(old.keySet());
        keys.addAll(proposed.keySet());
        for (String key : keys) {
            Object oldValue = old.get(key);
            Object newValue = proposed.get(key);
            if (!Objects.equals(oldValue, newValue)) {
                changed.put(key, newValue);
            }
        }
        return Collections.unmodifiableMap(changed);
    }

    private ReportTemplate require(Long id, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("id and tenant are required");
        }
        ReportTemplate template = templateMapper.selectOne(Wrappers.<ReportTemplate>lambdaQuery()
                .eq(ReportTemplate::getId, id)
                .eq(ReportTemplate::getTenantId, tenantId)
                .eq(ReportTemplate::getDeleteFlag, false));
        if (template == null) {
            throw new IllegalArgumentException("report template not found");
        }
        return template;
    }

    private ReportTemplateVO toVO(ReportTemplate template) {
        return new ReportTemplateVO(template.getId(), template.getTemplateKey(), template.getName(),
                template.getPerspective(), template.getScope(), sections(template), sectionTitles(template),
                displayParams(template), template.getStatus(), template.getVersion(), template.getRemark(),
                template.getCreatedAt(), template.getCreatedBy(), template.getCreatedByName());
    }

    private <T> Map<String, T> readMap(String json, TypeReference<Map<String, T>> type) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyMap();
        }
        try {
            Map<String, T> parsed = objectMapper.readValue(json, type);
            return parsed == null ? Collections.emptyMap()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(parsed));
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private String writeJson(Object value, String message) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalArgumentException(message);
        }
    }

    private record TemplateDraft(String name, String perspective, String scope,
                                 List<String> sections, Map<String, String> sectionTitles,
                                 Map<String, Object> displayParams) {
    }
}
