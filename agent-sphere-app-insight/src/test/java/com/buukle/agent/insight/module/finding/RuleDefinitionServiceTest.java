package com.buukle.agent.insight.module.finding;

import com.buukle.agent.insight.module.finding.entity.RuleDefinition;
import com.buukle.agent.insight.module.finding.mapper.RuleDefinitionMapper;
import com.buukle.agent.insight.module.finding.service.RuleDefinitionService;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RuleDefinitionServiceTest {

    private final RuleDefinitionMapper mapper = mock(RuleDefinitionMapper.class);
    private final RuleDefinitionService service = new RuleDefinitionService(mapper);
    private PackRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
    }

    @Test
    void syncsEveryRuleDeclaredByPack() {
        when(mapper.selectOne(any())).thenReturn(null);

        service.sync(1L, "manufacturing", registry.require("manufacturing"));

        verify(mapper, times(9)).insert(any(RuleDefinition.class));
    }
}
