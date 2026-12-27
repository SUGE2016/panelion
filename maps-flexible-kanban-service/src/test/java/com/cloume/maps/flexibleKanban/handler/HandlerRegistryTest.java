package com.cloume.maps.flexibleKanban.handler;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.workflow.WorkflowProvider;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

class HandlerRegistryTest {
    private final HandlerRegistry registry = new HandlerRegistry();
    private final WorkflowProvider provider = mock(WorkflowProvider.class);
    private final AppAccess access = mock(AppAccess.class);
    private final EventVo event = new EventVo();
    private final PageRoute route = new PageRoute();

    HandlerRegistryTest() {
        ReflectionTestUtils.setField(registry, "workflowProvider", provider);
        ReflectionTestUtils.setField(registry, "access", access);
        when(access.handlerScope("app")).thenReturn(new AppAccess.HandlerScope(true, Set.of()));
        route.setAppId("app");
        route.setHandler("calculate");
    }

    private ServiceHandler service(String name) {
        ServiceHandler handler = mock(ServiceHandler.class);
        when(handler.descriptor())
                .thenReturn(HandlerDescriptor.of(name, name, "service", "server"));
        return handler;
    }

    @Test
    void onlyExactRegisteredNamesCanStart() {
        JSONObject flow = new JSONObject();
        flow.put("name", "Calculate");
        flow.put("title", "calculate");
        when(provider.listHandlers()).thenReturn(List.of(flow));
        assertNull(registry.resolve("calculate"));
        assertEquals(EventResult.HANDLER_MISSING, registry.execute(event, route));
        verify(provider, never()).start(any(), any(), any());
        route.setHandler("Calculate");
        assertEquals(EventResult.OK, registry.execute(event, route));
        verify(provider).start(eq("Calculate"), same(event), any());
    }

    @Test
    void disabledRouteDoesNotResolveOrDispatch() {
        route.setEnabled(false);
        assertEquals(EventResult.OK, registry.execute(event, route));
        verifyNoInteractions(provider);
    }

    @Test
    void duplicateServicesNeverPickAWinner() {
        var first = service("calculate");
        var second = service("calculate");
        ReflectionTestUtils.setField(registry, "serviceHandlers", List.of(first, second));
        assertThrows(ResponseStatusException.class, registry::list);
        var ex = assertThrows(ResponseStatusException.class, () -> registry.execute(event, route));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(first, never()).execute(any(), any());
        verify(second, never()).execute(any(), any());
    }

    @Test
    void collisionsAcrossSourcesAreScopedToAffectedNames() {
        var local = service("calculate");
        ReflectionTestUtils.setField(registry, "serviceHandlers", List.of(local));
        var flow = new JSONObject();
        flow.put("name", "calculate");
        when(provider.listHandlers()).thenReturn(List.of(flow));
        assertThrows(ResponseStatusException.class, () -> registry.listForApp("app"));
        assertThrows(ResponseStatusException.class, () -> registry.execute(event, route));
        verify(local, never()).execute(any(), any());
        flow.put("name", "refresh");
        assertThrows(ResponseStatusException.class, () -> registry.resolve("refresh"));
        when(access.handlerScope("app"))
                .thenReturn(new AppAccess.HandlerScope(false, Set.of("calculate")));
        assertEquals(1, registry.listForApp("app").size());
        assertEquals(EventResult.OK, registry.execute(event, route));
        verify(local).execute(event, route);
        verify(provider, never()).start(any(), any(), any());
    }

    @Test
    void sameAliasInDifferentNamespacesRequiresAnExplicitChoice() {
        var local = service("calculate");
        local.descriptor().setNamespace("math");
        ReflectionTestUtils.setField(registry, "serviceHandlers", List.of(local));
        var flow = new JSONObject();
        flow.put("name", "flow-42");
        flow.put("handlerName", "calculate");
        flow.put("namespace", "vision");
        String id = "13c6f374-9fc9-46d2-9024-0342f2f7ba11";
        flow.put("handlerId", id);
        when(provider.listHandlers()).thenReturn(List.of(flow));
        assertEquals(4, registry.list().size());
        assertEquals(id, registry.resolve("vision.calculate").getId());
        assertEquals(
                "math.calculate", registry.resolve(local.descriptor().getId()).getQualifiedName());
        assertThrows(ResponseStatusException.class, () -> registry.execute(event, route));
        when(access.handlerScope("app"))
                .thenReturn(new AppAccess.HandlerScope(false, Set.of("calculate")));
        assertTrue(registry.listForApp("app").isEmpty());
        route.setHandler(id);
        assertThrows(ResponseStatusException.class, () -> registry.execute(event, route));
        verify(provider, never()).start(any(), any(), any());
        when(access.handlerScope("app")).thenReturn(new AppAccess.HandlerScope(false, Set.of(id)));
        assertEquals(1, registry.listForApp("app").size());
        flow.put("name", "new-target");
        flow.put("handlerName", "renamed");
        assertEquals(EventResult.OK, registry.execute(event, route));
        verify(provider).start(eq("new-target"), same(event), any());
        verify(local, never()).execute(any(), any());
    }

    @Test
    void duplicateIdAndDuplicateQualifiedNameAreBothRejected() {
        var a = service("calculate");
        var b = service("calculate");
        a.descriptor().setNamespace("math");
        b.descriptor().setNamespace("vision");
        ReflectionTestUtils.setField(registry, "serviceHandlers", List.of(a, b));
        route.setHandler(b.descriptor().getId());
        registry.execute(event, route);
        verify(b).execute(event, route);
        verify(a, never()).execute(any(), any());
        b.descriptor().setId(a.descriptor().getId());
        assertThrows(ResponseStatusException.class, registry::list);
        b.descriptor().setId("13c6f374-9fc9-46d2-9024-0342f2f7ba11");
        b.descriptor().setNamespace("math");
        assertThrows(ResponseStatusException.class, registry::list);
    }

    @Test
    void legacyEventValidatesDeclaredInputsAndCannotBypassTypedOutputs() {
        var flow =
                JSONObject.parseObject(
                        """
                        {"name":"calculate","inputSchema":{"type":"object","required":["quantity"],
                          "properties":{"quantity":{"type":"integer"}},"additionalProperties":false}}
                        """);
        when(provider.listHandlers()).thenReturn(List.of(flow));
        event.setData(java.util.Map.of("quantity", "7"));
        assertEquals(
                HttpStatus.UNPROCESSABLE_ENTITY,
                assertThrows(ResponseStatusException.class, () -> registry.execute(event, route))
                        .getStatusCode());
        verify(provider, never()).start(any(), any(), any());
        event.setData(java.util.Map.of("quantity", 7));
        assertEquals(EventResult.OK, registry.execute(event, route));
        flow.put("outputSchemas", JSONObject.parseObject("{\"done\":{\"type\":\"object\"}}"));
        assertEquals(
                HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class, () -> registry.execute(event, route))
                        .getStatusCode());
        verify(provider).start(eq("calculate"), same(event), any());
        flow.getJSONObject("inputSchema").put("$ref", "unsupported");
        assertEquals(
                HttpStatus.UNPROCESSABLE_ENTITY,
                assertThrows(ResponseStatusException.class, registry::list).getStatusCode());
    }
}
