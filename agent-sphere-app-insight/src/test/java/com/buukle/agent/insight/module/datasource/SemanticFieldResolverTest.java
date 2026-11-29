package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.datasource.service.SemanticFieldResolver;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SemanticFieldResolverTest {

    private SemanticFieldResolver resolver;

    @BeforeEach
    void setUp() {
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        resolver = new SemanticFieldResolver(registry);
    }

    @Test
    void resolvesManufacturingHeadersBySheetObjectType() {
        assertEquals("receivable_balance", resolver.resolve(
                "manufacturing", "月末应收账龄", "期末余额_元"));
        assertEquals("payable_balance", resolver.resolve(
                "manufacturing", "月末应付余额", "期末余额_元"));
        assertEquals("net_revenue", resolver.resolve(
                "manufacturing", "订单贡献核算", "净收入_元"));
        assertEquals("first_pass_qty", resolver.resolve(
                "manufacturing", "制程与成品检验", "首次合格数量_台"));
    }
}
