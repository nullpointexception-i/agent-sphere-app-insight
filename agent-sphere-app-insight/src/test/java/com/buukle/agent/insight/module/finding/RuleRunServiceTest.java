package com.buukle.agent.insight.module.finding;

import com.buukle.agent.insight.module.finding.dto.RuleRunVO;
import com.buukle.agent.insight.module.finding.entity.Finding;
import com.buukle.agent.insight.module.finding.entity.RuleDefinition;
import com.buukle.agent.insight.module.finding.entity.RuleRun;
import com.buukle.agent.insight.module.finding.mapper.RuleRunMapper;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.finding.service.RuleDefinitionService;
import com.buukle.agent.insight.module.finding.service.RuleRunService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RuleRunServiceTest {

    private final RuleDefinitionService definitionService = mock(RuleDefinitionService.class);
    private final FindingService findingService = mock(FindingService.class);
    private final RuleRunMapper runMapper = mock(RuleRunMapper.class);
    private final RuleRunService service =
            new RuleRunService(definitionService, findingService, runMapper);

    @Test
    void recordsRuleRunSummary() {
        when(definitionService.definitions(1L, "manufacturing"))
                .thenReturn(List.of(definition("D01")));
        when(findingService.scan(2L, 1L, 9L, "tester"))
                .thenReturn(List.of(new com.buukle.agent.insight.module.finding.dto.FindingVO(
                        1L, "D01", "SO-1", java.math.BigDecimal.TEN, "PENDING",
                        null, null, null, null)));

        RuleRunVO run = service.run(1L, "manufacturing", 2L, "2026-10", 9L, "tester");

        assertEquals(1, run.ruleCount());
        assertEquals(1, run.findingCount());
        verify(runMapper).insert(any(RuleRun.class));
    }

    private static RuleDefinition definition(String code) {
        RuleDefinition definition = new RuleDefinition();
        definition.setRuleCode(code);
        definition.setName(code);
        definition.setVersion("1.0.0");
        definition.setStatus("ACTIVE");
        return definition;
    }
}
