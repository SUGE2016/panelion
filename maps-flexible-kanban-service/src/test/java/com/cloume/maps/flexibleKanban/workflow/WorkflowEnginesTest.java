package com.cloume.maps.flexibleKanban.workflow;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.springframework.test.util.ReflectionTestUtils.setField;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.UserRepository;
import com.cloume.maps.flexibleKanban.handler.EventResult;
import com.cloume.maps.flexibleKanban.handler.HandlerDescriptor;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.security.access.AppAccess.HandlerScope;
import com.cloume.maps.flexibleKanban.workflow.WorkflowEngines.Connection;
import com.cloume.maps.flexibleKanban.workflow.routing.ReplyRouter;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

class WorkflowEnginesTest {
    private static final String HANDLER = "1550b8c3-c260-4aad-83ad-d6775e72081d";

    private WorkflowEngines engines(List<Connection> settings, WorkflowEngine... extensions) {
        return new WorkflowEngines(
                new WorkflowEngines.Settings(settings),
                List.of(extensions),
                new RestTemplate(),
                mock(UserRepository.class));
    }

    private HandlerRegistry registry(WorkflowEngines engines) {
        var registry = new HandlerRegistry();
        setField(registry, "workflowProvider", new NoopWorkflowProvider());
        setField(registry, "engines", engines);
        return registry;
    }

    // An in-process backend needs no server URL, HTTP gateway or Node-RED credentials.
    private record Local(String connectionId) implements WorkflowEngine {
        public List<HandlerDescriptor> handlers() {
            var operation = HandlerDescriptor.workflow("calculate", "Calculate");
            operation.setId(HANDLER);
            return List.of(operation);
        }

        public Prepared prepare(HandlerDescriptor handler, JSONObject config) {
            return new Prepared(
                    "local-worker",
                    (context, input, ticket, reply) -> {
                        var data = new JSONObject();
                        data.put("value", input.getIntValue("quantity") * 3);
                        reply.accept(
                                new ReplyRouter.Result(
                                        "answer",
                                        1,
                                        ReplyRouter.Kind.COMPLETED,
                                        "calculated",
                                        data.toJSONString()));
                    });
        }
    }

    @Test
    void localEngineUsesTheSamePublishedContractAndScopedReply() {
        var catalog = registry(engines(null, new Local("local"))).catalog();
        var handler = catalog.require(new HandlerScope(false, Set.of(HANDLER)), HANDLER);
        assertSame(handler, catalog.resolve("local.calculate"));
        assertEquals(List.of("START"), handler.getWorkflowCapabilities());
        assertNull(catalog.resolve("calculate"));
        assertNull(
                catalog.grant(
                        new HandlerScope(false, Set.of("calculate", "local.calculate")), handler));
        var config = new JSONObject();
        assertThrows(ResponseStatusException.class, () -> catalog.prepare(handler, config));
        config.put("handlerContract", handler.contractIdentity());
        var prepared = catalog.prepare(handler, config);
        var replies = new ArrayList<ReplyRouter.Result>();
        prepared.dispatch().send(null, new JSONObject(Map.of("quantity", 7)), null, replies::add);
        assertEquals(1, replies.size());
        assertEquals(21, JSONObject.parseObject(replies.get(0).json()).getIntValue("value"));

        var moved = registry(engines(null, new Local("replacement"))).catalog();
        assertThrows(
                ResponseStatusException.class, () -> moved.prepare(moved.resolve(HANDLER), config));
        config.put("workflowRevision", "pinned");
        assertThrows(ResponseStatusException.class, () -> catalog.prepare(handler, config));
    }

    @Test
    void n8nRestrictsEndpointAndOutputAndRejectsInvalidRevisionPins() {
        var mapping = Map.of("doubleIt", HANDLER);
        var token = "synthetic-test-only";
        for (String url :
                List.of(
                        "http://example.org/webhook/",
                        "https://user@host/webhook/",
                        "https://host/webhook-test/",
                        "https://host/webhook/?url=other")) {
            assertThrows(
                    IllegalArgumentException.class,
                    () ->
                            engines(
                                    List.of(
                                            new Connection(
                                                    "auto", "n8n", url, null, token, mapping))));
        }
        var engines =
                engines(
                        List.of(
                                new Connection(
                                        "auto",
                                        "n8n",
                                        "https://host/webhook/",
                                        null,
                                        token,
                                        mapping)));
        var catalog = registry(engines).catalog();
        var handler = catalog.resolve(HANDLER);
        var config = new JSONObject();
        config.put("handlerContract", handler.contractIdentity());
        config.put("outputs", JSONObject.parseObject("{'done':'widget'}"));
        var dispatch = catalog.prepare(handler, config);
        assertEquals("https://host/webhook/" + HANDLER, dispatch.control().destination());
        assertFalse(dispatch.control().canCancel());
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        engines(
                                List.of(
                                        new Connection(
                                                "auto",
                                                "n8n",
                                                "https://host/webhook/",
                                                null,
                                                null,
                                                mapping))));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        engines(
                                List.of(
                                        new Connection(
                                                "auto",
                                                "n8n",
                                                "https://host/webhook/",
                                                null,
                                                token,
                                                Map.of()))));
        config.put("workflowRevision", "v1");
        assertThrows(ResponseStatusException.class, () -> catalog.prepare(handler, config));
        config.remove("workflowRevision");
        config.getJSONObject("outputs").put("another", "other");
        assertThrows(ResponseStatusException.class, () -> catalog.prepare(handler, config));
    }

    @Test
    void reservedEnginesNeverExposeOrDispatchHandlers() {
        var backends =
                engines(
                        List.of(
                                new Connection(
                                        "automation",
                                        "n8n",
                                        null,
                                        null,
                                        null,
                                        Map.of("calculate", HANDLER)),
                                new Connection("process", "zeebe", null, null, null, null)));
        assertEquals(2, backends.all().size());
        for (var backend : backends.all()) {
            assertTrue(backend.capabilities().isEmpty());
            assertTrue(backend.handlers().isEmpty());
            assertThrows(UnsupportedOperationException.class, () -> backend.prepare(null, null));
        }
        assertNull(registry(backends).resolve(HANDLER));
    }

    @Test
    void rejectDuplicateConnectionsAndHandlerTakeover() {
        assertThrows(
                IllegalArgumentException.class,
                () -> engines(null, new Local("same"), new Local("same")));
        assertThrows(IllegalArgumentException.class, () -> engines(null, new Local("platform")));
        var duplicate = registry(engines(null, new Local("one"), new Local("two")));
        assertThrows(ResponseStatusException.class, duplicate::catalog);
    }

    @Test
    void validateConfigurationWithoutExposingCredentials() {
        var connection =
                new Connection(
                        "north",
                        "nodered",
                        "http://localhost:1880/panelion/execute",
                        "runner",
                        "secret-value",
                        Map.of("calculate", HANDLER));
        assertFalse(
                new WorkflowEngines.Settings(List.of(connection))
                        .toString()
                        .contains("secret-value"));
        assertTrue(engines(List.of(connection)).isExecutionUser("runner"));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        engines(
                                List.of(
                                        new Connection(
                                                "missing", "nodered", null, "runner", null,
                                                Map.of()))));
        assertThrows(
                ResponseStatusException.class,
                () ->
                        engines(
                                List.of(
                                        new Connection(
                                                "invalid",
                                                "nodered",
                                                "http://localhost/?token=value",
                                                "runner",
                                                "secret-value",
                                                Map.of("calculate", HANDLER)))));
        assertThrows(
                IllegalArgumentException.class,
                () -> engines(List.of(new Connection("wrong", "missing", null, null, null, null))));
    }

    @Test
    void missingLegacyStartUrlNeverReportsSuccess() {
        var http = new RestTemplate();
        for (var provider :
                List.of(new BPMNWorkflowProvider(http), new NodeRedWorkflowProvider(http))) {
            assertEquals(EventResult.EXECUTE_FAILED, provider.start("calculate", null, null));
        }
    }
}
