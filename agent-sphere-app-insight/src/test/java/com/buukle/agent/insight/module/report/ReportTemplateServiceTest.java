package com.buukle.agent.insight.module.report;

import com.buukle.agent.insight.module.report.dto.ReportTemplateCreateDTO;
import com.buukle.agent.insight.module.report.dto.ReportTemplateDiffVO;
import com.buukle.agent.insight.module.report.dto.ReportTemplateVO;
import com.buukle.agent.insight.module.report.entity.ReportTemplate;
import com.buukle.agent.insight.module.report.mapper.ReportTemplateMapper;
import com.buukle.agent.insight.module.report.service.ReportTemplateService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportTemplateServiceTest {

    private final ReportTemplateMapper mapper = mock(ReportTemplateMapper.class);
    private final ReportTemplateService service = new ReportTemplateService(mapper, new ObjectMapper());

    @Test
    void savesPerspectiveOrderedSectionsTitlesAndDisplayParametersWithoutMonthFacts() {
        ReportTemplateCreateDTO request = new ReportTemplateCreateDTO(
                "销售月报",
                "SALES",
                "ALL",
                List.of("ORDER_VALUE", "PRODUCT_CONTRIBUTION"),
                Map.of("ORDER_VALUE", "订单价值（调整版）"),
                Map.of("rankLimit", 5),
                "只保存结构",
                null);
        doAnswer(invocation -> {
            ReportTemplate template = invocation.getArgument(0);
            template.setId(42L);
            return 1;
        }).when(mapper).insert(any(ReportTemplate.class));

        ReportTemplateVO saved = service.create(request, 9L, 7L, "analyst");

        assertEquals(42L, saved.id());
        assertEquals("SALES", saved.perspective());
        assertEquals(List.of("ORDER_VALUE", "PRODUCT_CONTRIBUTION"), saved.sections());
        assertEquals("订单价值（调整版）", saved.sectionTitles().get("ORDER_VALUE"));
        assertEquals(5, saved.displayParams().get("rankLimit"));
        assertEquals(1, saved.version());
        verify(mapper).insert(any(ReportTemplate.class));
    }

    @Test
    void salesRankingTemplatesStoreOnlySupportedRulesWithoutGroupFacts() {
        var valid = Map.of("dimension", "sales_channel", "metricCode", "REFUND_RATE", "limit", 5);
        for (var invalid : List.of(List.of(valid, valid),
                List.of(Map.of("dimension", "user_id", "metricCode", "SALES_REVENUE", "limit", 3)),
                List.of(Map.of("dimension", "sales_channel", "metricCode", "AOV", "limit", 5)),
                List.of(Map.of("dimension", "product_code", "metricCode", "SALES_REVENUE", "limit", 1.5)),
                List.of(Map.of("dimension", "product_code", "metricCode", "REFUND_RATE", "limit", 3, "value", 40)))) {
            var draft = new ReportTemplateCreateDTO("Rankings", "SALES", "ALL", List.of("ORDER_VALUE"),
                    Map.of(), Map.of("salesRankings", invalid), null, null);
            assertThrows(IllegalArgumentException.class, () -> service.create(draft, 9L, 7L, "analyst"));
        }
        var rules = Map.<String, Object>of("salesRankings", List.of(valid));
        var sales = new ReportTemplateCreateDTO("Rankings", "SALES", "ALL", List.of("ORDER_VALUE"),
                Map.of(), rules, null, null);
        assertEquals(rules, service.create(sales, 9L, 7L, "analyst").displayParams());
    }

    @Test
    void costAndExpenseTemplatesAcceptOnlyNonSalesRulesWithoutFrozenFacts() {
        var cost = Map.of("dimension", "product_code", "metricCode", "DIRECT_COST", "limit", 20);
        var expense = Map.of("dimension", "expense_category", "metricCode", "VARIABLE_COST", "limit", 6);
        var valid = Map.<String, Object>of("costRankings", List.of(cost), "expenseRankings", List.of(expense));
        var template = new ReportTemplateCreateDTO("Costs", "ENTERPRISE", "ALL", List.of("PROFIT_BREAKDOWN"),
                Map.of(), valid, null, null);
        assertEquals(valid, service.create(template, 9L, 7L, "reviewer").displayParams());
        for (var invalid : List.of(Map.<String, Object>of("costRankings", List.of(cost, cost)),
                Map.<String, Object>of("costRankings", List.of(expense)),
                Map.<String, Object>of("expenseRankings", List.of(cost)),
                Map.<String, Object>of("expenseRankings", List.of(Map.of("dimension", "expense_category",
                        "metricCode", "VARIABLE_COST", "limit", 21))),
                Map.<String, Object>of("costRankings", List.of(Map.of("dimension", "product_code",
                        "metricCode", "DIRECT_COST", "limit", 2, "value", 47552))))) {
            var draft = new ReportTemplateCreateDTO("Costs", "MANUFACTURING", "ALL", List.of("COST_OVERVIEW"),
                    Map.of(), invalid, null, null);
            assertThrows(IllegalArgumentException.class, () -> service.create(draft, 9L, 7L, "reviewer"));
        }
        var sales = new ReportTemplateCreateDTO("Costs", "SALES", "ALL", List.of("ORDER_VALUE"),
                Map.of(), valid, null, null);
        assertThrows(IllegalArgumentException.class, () -> service.create(sales, 9L, 7L, "reviewer"));
    }

    @Test
    void rejectsEmptyDuplicateAndPerspectiveMismatchedTemplates() {
        when(mapper.selectList(any())).thenReturn(List.of(existing(8L, "Sales", "SALES", 1)));

        IllegalArgumentException empty = assertThrows(IllegalArgumentException.class,
                () -> service.create(new ReportTemplateCreateDTO(
                        "New", "SALES", "ALL", List.of(), Map.of(), Map.of(), null, null),
                        9L, 7L, "analyst"));
        assertEquals("at least one report section is required", empty.getMessage());

        IllegalArgumentException duplicate = assertThrows(IllegalArgumentException.class,
                () -> service.create(new ReportTemplateCreateDTO(
                        "Sales", "SALES", "ALL", List.of("ORDER_VALUE"), Map.of(), Map.of(), null, null),
                        9L, 7L, "analyst"));
        assertEquals("template name already exists in this perspective", duplicate.getMessage());

        IllegalArgumentException mismatch = assertThrows(IllegalArgumentException.class,
                () -> service.create(new ReportTemplateCreateDTO(
                        "Manufacturing", "MANUFACTURING", "ALL",
                        List.of("ORDER_VALUE"), Map.of(), Map.of(), null, null),
                        9L, 7L, "analyst"));
        assertEquals("sections do not belong to the selected perspective", mismatch.getMessage());
    }

    @Test
    void hidesLegacyTemplatesFromTheCurrentTemplateCatalog() {
        when(mapper.selectList(any())).thenReturn(List.of(
                existing(8L, "Legacy", "LEGACY", 1),
                existing(9L, "Sales", "SALES", 1)));

        List<ReportTemplateVO> templates = service.list(9L);

        assertEquals(List.of("Sales"), templates.stream().map(ReportTemplateVO::name).toList());
    }

    @Test
    void updatesAsANewVersionAndRejectsStaleEditors() {
        ReportTemplate current = existing(8L, "Sales", "SALES", 2);
        current.setTemplateKey("template-sales");
        when(mapper.selectOne(any())).thenReturn(current);
        doAnswer(invocation -> {
            ReportTemplate template = invocation.getArgument(0);
            template.setId(11L);
            return 1;
        }).when(mapper).insert(any(ReportTemplate.class));

        ReportTemplateVO updated = service.update(8L, new ReportTemplateCreateDTO(
                "Sales revised", "SALES", "ALL", List.of("PRODUCT_CONTRIBUTION"),
                Map.of(), Map.of("showEvidence", true), null, 2), 9L, 7L, "second");

        assertEquals(11L, updated.id());
        assertEquals(3, updated.version());
        assertEquals("template-sales", updated.templateKey());
        assertNotEquals("Sales revised", current.getName());
        verify(mapper).insert(any(ReportTemplate.class));

        when(mapper.selectOne(any())).thenReturn(current);
        IllegalArgumentException conflict = assertThrows(IllegalArgumentException.class,
                () -> service.update(8L, new ReportTemplateCreateDTO(
                        "Sales stale", "SALES", "ALL", List.of("ORDER_VALUE"),
                        Map.of(), Map.of(), null, 1), 9L, 7L, "first"));
        assertEquals("template version conflict; reload the latest version", conflict.getMessage());
    }

    @Test
    void updateWritesTheAuditIdentityOfTheEditorOnTheNewVersion() {
        ReportTemplate current = existing(8L, "Sales", "SALES", 2);
        current.setTemplateKey("template-sales");
        when(mapper.selectOne(any())).thenReturn(current);
        var inserted = new ArrayList<ReportTemplate>();
        doAnswer(invocation -> {
            ReportTemplate template = invocation.getArgument(0);
            template.setId(11L);
            inserted.add(template);
            return 1;
        }).when(mapper).insert(any(ReportTemplate.class));

        service.update(8L, new ReportTemplateCreateDTO(
                "Sales revised", "SALES", "ALL", List.of("PRODUCT_CONTRIBUTION"),
                Map.of(), Map.of(), null, 2), 9L, 7L, "editor");

        assertEquals(1, inserted.size());
        assertEquals(7L, inserted.get(0).getCreatedBy());
        assertEquals("editor", inserted.get(0).getCreatedByName());
    }

    @Test
    void everyUpdatePathRequiresAuditIdentity() {
        for (Method method : ReportTemplateService.class.getMethods()) {
            if ("update".equals(method.getName())) {
                assertEquals(5, method.getParameterCount(),
                        "update must carry userId and username; identity-less overloads write null audit columns");
            }
        }
    }

    @Test
    void previewsDiffWithoutWritingAndListsImmutableVersions() {
        ReportTemplate current = existing(8L, "Sales", "SALES", 2);
        current.setTemplateKey("template-sales");
        current.setSections("[\"ORDER_VALUE\"]");
        current.setSectionTitles("{\"ORDER_VALUE\":\"Order value\"}");
        when(mapper.selectOne(any())).thenReturn(current);

        ReportTemplateDiffVO diff = service.previewUpdate(8L, new ReportTemplateCreateDTO(
                "Sales v2", "SALES", "ALL",
                List.of("PRODUCT_CONTRIBUTION", "ORDER_VALUE"),
                Map.of("ORDER_VALUE", "Order value renamed"),
                Map.of("rankLimit", 3), null, 2), 9L);

        assertEquals(2, diff.currentVersion());
        assertEquals("Sales v2", diff.proposedName());
        assertEquals(List.of("PRODUCT_CONTRIBUTION"), diff.addedSections());
        assertEquals(List.of(), diff.removedSections());
        assertEquals(false, diff.orderChanged());
        assertEquals("Order value renamed", diff.changedTitles().get("ORDER_VALUE"));
        verify(mapper).selectOne(any());

        when(mapper.selectList(any())).thenReturn(List.of(current));
        assertEquals(1, service.versions(8L, 9L).size());
    }

    private static ReportTemplate existing(Long id, String name, String perspective, int version) {
        ReportTemplate template = new ReportTemplate();
        template.setId(id);
        // V55 backfilled every legacy row with 'legacy-' || id; keys are never null after it.
        template.setTemplateKey("legacy-" + id);
        template.setTenantId(9L);
        template.setName(name);
        template.setPerspective(perspective);
        template.setScope("ALL");
        template.setSections("[\"ORDER_VALUE\"]");
        template.setVersion(version);
        template.setDeleteFlag(false);
        template.setStatus(ReportTemplateService.STATUS_PUBLISHED);
        return template;
    }
}
