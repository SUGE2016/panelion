package com.cloume.maps.flexibleKanban.workflow.routing;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.handler.*;
import com.cloume.maps.flexibleKanban.model.client.*;
import com.cloume.maps.flexibleKanban.security.AccessTokenDenylist;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.workflow.WorkflowEngine;
import com.cloume.maps.flexibleKanban.workflow.WorkflowEngines;
import com.cloume.maps.flexibleKanban.workflow.WorkflowProvider;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

class ScopedAdapterTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void enforcePublishedContractForServiceAndNamedEngine(boolean named, @TempDir Path dir) {
        var access = mock(AppAccess.class);
        var registry = new HandlerRegistry();
        var provider = mock(WorkflowProvider.class);
        ReflectionTestUtils.setField(registry, "workflowProvider", provider);
        var schema =
                JSON.parseObject(
                        """
                        {"type":"object","required":["value"],"properties":{"value":{"type":"integer"}}}
                        """);
        var outputs = new JSONObject(Map.of("done", schema));
        var flow =
                JSON.parseObject(
                        """
                        {"name":"remote","namespace":"math","handlerName":"double","args":["factor"]}
                        """);
        flow.put("inputSchema", schema);
        flow.put("outputSchemas", outputs);
        when(provider.listHandlers()).thenReturn(List.of(flow));
        var published = registry.resolve("math.double");
        var id = published.getId();
        when(access.handlerScope("app")).thenReturn(new AppAccess.HandlerScope(false, Set.of(id)));
        var config =
                JSON.parseObject(
                        """
                        {"factor":2,"outputs":{"done":"widget"}}
                        """);
        config.put("handlerContract", published.contractIdentity());
        config.put("inputSchema", schema);
        config.put("outputSchemas", outputs);
        var route = new PageRouteClient();
        route.setId("binding");
        route.setAppId("app");
        route.setFromPageId("page");
        route.setWidgetId("widget");
        route.setEventName("click");
        route.setHandler(id);
        route.setDataString(config.toJSONString());
        var bindings = mock(PageRouteClientRepository.class);
        when(bindings.findById("binding")).thenReturn(Optional.of(route));
        var apps = mock(AppClientRepository.class);
        var app = new AppClient();
        app.setIsRelease(true);
        app.setReleaseVersion(1);
        when(apps.findById("app")).thenReturn(Optional.of(app));
        var pages = mock(PageClientRepository.class);
        var page = new MapsPageClient();
        page.setAppId("app");
        when(pages.findById("page")).thenReturn(Optional.of(page));
        var panels = mock(PanelForPageClientRepository.class);
        var panel = new PanelForPageClient();
        panel.setId("panel");
        when(panels.findAllByPageIdAndIsRemovedFalse("page")).thenReturn(List.of(panel));
        var widgets = mock(PanelWidgetRelationClientRepository.class);
        var widget = new PanelWidgetRelationClient();
        widget.setId("widget");
        when(widgets.findAllByPanelId("panel")).thenReturn(List.of(widget));
        var users = mock(UserRepository.class, RETURNS_MOCKS);
        var source = new DriverManagerDataSource("jdbc:sqlite:" + dir.resolve("handler.db"));
        var jdbc = new JdbcTemplate(source);
        var service =
                new ScopedWorkflowService(
                        access,
                        registry,
                        apps,
                        pages,
                        bindings,
                        panels,
                        widgets,
                        users,
                        null,
                        mock(AccessTokenDenylist.class),
                        jdbc,
                        new JdbcReplyStore(source));
        service.initialize();
        jdbc.update(
                "INSERT INTO workflow_subscription VALUES"
                        + " ('tab','admin','session','app','page','1',?,0)",
                System.currentTimeMillis() + 60000);
        var actor = new RequestContext.Identity("admin", "session");

        when(provider.listHandlers()).thenReturn(List.of());
        var local = HandlerDescriptor.of("double", "Double", "service", "server", "factor");
        local.setId(id);
        local.setInputSchema(schema);
        local.setOutputSchemas(outputs);
        var calls = new AtomicInteger();
        var deferred = new AtomicReference<Consumer<ReplyRouter.Result>>();
        ServiceHandler.Scoped impl =
                new ServiceHandler.Scoped() {
                    public HandlerDescriptor descriptor() {
                        return local;
                    }

                    public void handle(
                            JSONObject input, JSONObject args, Consumer<ReplyRouter.Result> reply) {
                        assertEquals(Set.of("factor"), args.keySet());
                        int value = input.getIntValue("value") * args.getIntValue("factor");
                        calls.incrementAndGet();
                        if (input.getIntValue("value") == 9) {
                            deferred.set(reply);
                            throw new IllegalStateException("Acknowledgement timeout");
                        }
                        var json =
                                input.getIntValue("value") == 7
                                        ? "{\"value\":" + value + "}"
                                        : "{}";
                        reply.accept(
                                new ReplyRouter.Result(
                                        "r", 1, ReplyRouter.Kind.COMPLETED, "done", json));
                    }
                };
        if (named) {
            var engine =
                    new WorkflowEngine() {
                        public String connectionId() {
                            return "embedded";
                        }

                        public List<HandlerDescriptor> handlers() {
                            return List.of(local);
                        }

                        public Prepared prepare(HandlerDescriptor op, JSONObject binding) {
                            return impl.prepare(op, binding);
                        }
                    };
            var engines =
                    new WorkflowEngines(
                            new WorkflowEngines.Settings(null),
                            List.of(engine),
                            new RestTemplate(),
                            users);
            ReflectionTestUtils.setField(registry, "engines", engines);
            // Moving to a named connection requires an explicit publish, even for the same UUID.
            var unpinned =
                    new ScopedWorkflowService.Start(
                            "tab", "binding", "unbound", new JSONObject(Map.of("value", 7)));
            assertEquals(
                    409,
                    assertThrows(
                                    ResponseStatusException.class,
                                    () -> service.start(actor, unpinned))
                            .getStatusCode()
                            .value());
            config.put("handlerContract", registry.resolve(id).contractIdentity());
            route.setDataString(config.toJSONString());
        } else {
            ReflectionTestUtils.setField(registry, "serviceHandlers", List.of(impl));
        }
        var bad =
                new ScopedWorkflowService.Start(
                        "tab", "binding", "bad", JSON.parseObject("{\"value\":\"7\"}"));
        assertEquals(
                422,
                assertThrows(ResponseStatusException.class, () -> service.start(actor, bad))
                        .getStatusCode()
                        .value());
        var data = JSON.parseObject("{\"value\":7}");
        var input = new ScopedWorkflowService.Start("tab", "binding", "ok", data);
        var receipt = service.start(actor, input);
        assertEquals("accepted", receipt.get("state"));
        assertEquals(receipt, service.start(actor, input));
        var history = service.results(actor, "tab", (String) receipt.get("executionId"), 0);
        assertEquals("{\"value\":14}", history.get(0).result().json());
        var invalid =
                new ScopedWorkflowService.Start(
                        "tab", "binding", "wrong-output", new JSONObject(Map.of("value", 8)));
        for (int attempt = 0; attempt < 2; attempt++)
            assertEquals(
                    ReplyRouter.Code.INVALID_RESULT,
                    assertThrows(ReplyRouter.Rejected.class, () -> service.start(actor, invalid))
                            .code());
        assertEquals(2, calls.get());
        var uncertain =
                new ScopedWorkflowService.Start(
                        "tab", "binding", "timeout", new JSONObject(Map.of("value", 9)));
        var pending = service.start(actor, uncertain);
        assertEquals("unknown", pending.get("state"));
        assertEquals(pending, service.start(actor, uncertain));
        var execution = (String) pending.get("executionId");
        assertEquals(
                ReplyRouter.Code.CANCELLATION_UNSUPPORTED,
                assertThrows(
                                ReplyRouter.Rejected.class,
                                () -> service.cancel(actor, "tab", execution, false))
                        .code());
        assertEquals("unknown", service.verify(actor, "tab", execution).get("dispatch"));
        deferred.get()
                .accept(
                        new ReplyRouter.Result(
                                "late",
                                1,
                                ReplyRouter.Kind.COMPLETED,
                                "done",
                                JSON.toJSONString(Map.of("value", 18))));
        assertEquals("COMPLETED", service.status(actor, "tab", execution).get("outcome"));
        assertEquals(1, service.results(actor, "tab", execution, 0).size());
        assertEquals(3, calls.get());
        widget.setIsRemoved(true);
        assertEquals(
                ReplyRouter.Code.FORBIDDEN,
                assertThrows(
                                ReplyRouter.Rejected.class,
                                () -> service.results(actor, "tab", execution, 0))
                        .code());
        widget.setIsRemoved(false);
        page.setIsRemoved(true);
        assertEquals(
                ReplyRouter.Code.FORBIDDEN,
                assertThrows(
                                ReplyRouter.Rejected.class,
                                () -> service.status(actor, "tab", execution))
                        .code());
        verify(provider, never()).start(any(), any(), any());
    }
}
