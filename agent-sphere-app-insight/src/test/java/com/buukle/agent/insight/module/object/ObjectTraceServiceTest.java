package com.buukle.agent.insight.module.object;

import com.buukle.agent.insight.module.object.entity.InsightObjectLink;
import com.buukle.agent.insight.module.object.entity.InsightObjectRef;
import com.buukle.agent.insight.module.object.entity.InsightObjectType;
import com.buukle.agent.insight.module.object.mapper.InsightObjectLinkMapper;
import com.buukle.agent.insight.module.object.mapper.InsightObjectRefMapper;
import com.buukle.agent.insight.module.object.mapper.InsightObjectTypeMapper;
import com.buukle.agent.insight.module.object.service.ObjectTraceService;
import com.buukle.agent.insight.pack.PackManifest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ObjectTraceServiceTest {

    private final InsightObjectTypeMapper typeMapper = mock(InsightObjectTypeMapper.class);
    private final InsightObjectRefMapper refMapper = mock(InsightObjectRefMapper.class);
    private final InsightObjectLinkMapper linkMapper = mock(InsightObjectLinkMapper.class);
    private final ObjectTraceService service =
            new ObjectTraceService(typeMapper, refMapper, linkMapper, new ObjectMapper());

    @Test
    void registersDeclaredObjectTypes() {
        when(typeMapper.selectOne(any())).thenReturn(null);

        service.syncTypes(1L, "manufacturing", manifest());

        verify(typeMapper).insert(any(InsightObjectType.class));
    }

    @Test
    void insertsObjectReference() {
        when(refMapper.selectOne(any())).thenReturn(null);

        InsightObjectRef ref = service.upsertRef(1L, "manufacturing", "order_line",
                "SO-1", "Order SO-1", "sales_order_line", "{}", null);

        assertEquals("SO-1", ref.getObjectKey());
        verify(refMapper).insert(any(InsightObjectRef.class));
    }

    @Test
    void insertsObjectLink() {
        InsightObjectLink link = service.link(1L, "manufacturing", "order_line_product",
                "order_line", "SO-1", "product", "P001", "sales_order_line", null, null);

        assertEquals("P001", link.getToKey());
        verify(linkMapper).insert(any(InsightObjectLink.class));
    }

    private static PackManifest manifest() {
        PackManifest.ObjectType objectType = new PackManifest.ObjectType(
                "order_line", "Sales order line", "order_line",
                List.of("order_line_id"), "signed_month");
        PackManifest.Relation relation = new PackManifest.Relation(
                "order_line_product", "order_line", "product",
                "product_code", "product_code", "N:1");
        return new PackManifest("manufacturing", "Manufacturing", "1.0.0",
                ">=1.0 <2.0", "ACTIVE", List.of(objectType), List.of(relation),
                List.of(), List.of(), List.of(), List.of(), List.of());
    }
}
