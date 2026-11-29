package com.buukle.agent.insight.pack;

import com.buukle.agent.insight.pack.dto.PackBindDTO;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import com.buukle.agent.insight.pack.entity.PackBinding;
import com.buukle.agent.insight.pack.mapper.PackBindingMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PackBindingServiceTest {

    private final PackRegistry registry = mock(PackRegistry.class);
    private final PackBindingMapper mapper = mock(PackBindingMapper.class);
    private final PackBindingService service =
            new PackBindingService(registry, mapper, new ObjectMapper());

    @Test
    void bindsTenantToCurrentManifestVersion() {
        when(registry.require("manufacturing")).thenReturn(manifest());
        when(mapper.selectOne(any())).thenReturn(null);

        PackBindingVO binding = service.bind(1L, "manufacturing",
                new PackBindDTO(null, null), 9L, "tester");

        assertEquals("manufacturing", binding.packCode());
        assertEquals("1.0.0", binding.packVersion());
        assertEquals("ACTIVE", binding.status());
        verify(mapper).insert(any(PackBinding.class));
    }

    @Test
    void rejectsUnknownVersion() {
        when(registry.require("manufacturing")).thenReturn(manifest());

        assertThrows(IllegalArgumentException.class, () -> service.bind(1L,
                "manufacturing", new PackBindDTO("9.9.9", null), 9L, "tester"));
    }

    private static PackManifest manifest() {
        return new PackManifest("manufacturing", "Manufacturing", "1.0.0",
                ">=1.0 <2.0", "ACTIVE", List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of());
    }
}
