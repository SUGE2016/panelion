package com.cloume.maps.flexibleKanban.workflow;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson.JSON;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

class NodeRedWorkflowProviderTest {
    private static final String FIRST = "11111111-1111-4111-8111-111111111111";
    private static final String SECOND = "22222222-2222-4222-8222-222222222222";

    private HandlerRegistry registry(String nodes) {
        var provider = spy(new NodeRedWorkflowProvider(new RestTemplate()));
        ReflectionTestUtils.setField(provider, "baseUrl", "http://localhost");
        doReturn(JSON.parse(nodes)).when(provider).getJson(eq("http://localhost/flows"), any());
        var registry = new HandlerRegistry();
        ReflectionTestUtils.setField(registry, "workflowProvider", provider);
        return registry;
    }

    @Test
    void discoversIndependentContractsRegardlessOfOrderOrTabName() {
        var catalog = registry("""
                {"flows":[
                  {"type":"panelion-event","z":"tab","handlerId":"%s","name":"Calculate",
                   "info":"{\\"handlerName\\":\\"double\\",\\"inputs\\":[\\"quantity\\"]}"},
                  {"type":"tab","id":"tab","label":"Renamed","outputs":["legacy"]},
                  {"type":"panelion-event","z":"tab","handlerId":"%s",
                   "outputSchemas":{"done":{"type":"object"}}}
                ]}
                """.formatted(FIRST, SECOND)).catalog();
        assertNull(catalog.resolve("tab"));
        var first = catalog.resolve("double");
        assertSame(first, catalog.resolve(FIRST));
        assertEquals("Calculate", first.getTitle());
        assertEquals(FIRST, first.executionTarget());
        assertEquals(java.util.List.of("quantity"), first.getInputs());
        assertTrue(first.getOutputs().isEmpty());
        assertEquals(java.util.List.of("done"), catalog.resolve(SECOND).getOutputs());
    }

    @Test
    void keepsLegacyTargetsAndSkipsDisabledAndOrphanEvents() {
        var catalog = registry("""
                [{"type":"tab","id":"directory","inputs":["sku"]},
                 {"type":"tab","id":"mixed"},
                 {"type":"panelion-event","z":"mixed"},
                 {"type":"panelion-event","z":"mixed","handlerId":"%s"},
                 {"type":"panelion-event","z":"mixed","handlerId":"%s","d":true},
                 {"type":"tab","id":"off","disabled":true},
                 {"type":"panelion-event","z":"off","handlerId":"%s"},
                 {"type":"panelion-event","z":"missing","handlerId":"%s"}]
                """.formatted(FIRST, SECOND, SECOND, SECOND)).catalog();
        assertEquals("mixed", catalog.resolve("mixed").executionTarget());
        assertEquals(java.util.List.of("sku"), catalog.resolve("directory").getInputs());
        assertNotNull(catalog.resolve(FIRST));
        assertNull(catalog.resolve(SECOND));
    }

    @Test
    void rejectsDuplicateEventIdentity() {
        var registry = registry("""
                [{"type":"tab","id":"tab"},
                 {"type":"panelion-event","z":"tab","handlerId":"%s"},
                 {"type":"panelion-event","z":"tab","handlerId":"%s"}]
                """.formatted(FIRST, FIRST));
        assertEquals(409, assertThrows(ResponseStatusException.class, registry::catalog).getStatusCode().value());
    }
}
