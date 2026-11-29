package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.datasource.service.DerivedFieldService;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DerivedFieldServiceTest {

    private DerivedFieldService service;

    @BeforeEach
    void setUp() {
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        service = new DerivedFieldService(registry);
    }

    @Test
    void computesOnTimeAndDeliveredFlags() {
        Map<String, String> row = new HashMap<>();
        row.put("实际签收日期", "2024-11-21");
        row.put("承诺签收日期", "2024-11-22");

        service.enrich("manufacturing", "发货签收与物流费", row);

        assertEquals("1", row.get("on_time"));
        assertEquals("1", row.get("delivered"));
    }

    @Test
    void marksLateDeliveryAsNotOnTime() {
        Map<String, String> row = new HashMap<>();
        row.put("实际签收日期", "2024-11-25");
        row.put("承诺签收日期", "2024-11-22");

        service.enrich("manufacturing", "发货签收与物流费", row);

        assertEquals("0", row.get("on_time"));
    }
}
