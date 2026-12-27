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
import com.cloume.maps.flexibleKanban.workflow.WorkflowProvider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

class ScopedAdapterTest {
    @Test
    void samePublishedIdAndContractCanMoveToJavaWithValidatedDurableReplies(@TempDir Path dir) {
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
        ServiceHandler.Scoped impl =
                new ServiceHandler.Scoped() {
                    public HandlerDescriptor descriptor() {
                        return local;
                    }

                    public void handle(
                            JSONObject input, JSONObject args, Consumer<ReplyRouter.Result> reply) {
                        assertEquals(Set.of("factor"), args.keySet());
                        int value = input.getIntValue("value") * args.getIntValue("factor");
                        var json =
                                calls.incrementAndGet() == 1 ? "{\"value\":" + value + "}" : "{}";
                        reply.accept(
                                new ReplyRouter.Result(
                                        "r", 1, ReplyRouter.Kind.COMPLETED, "done", json));
                    }
                };
        ReflectionTestUtils.setField(registry, "serviceHandlers", List.of(impl));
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
        var invalid = new ScopedWorkflowService.Start("tab", "binding", "wrong-output", data);
        for (int attempt = 0; attempt < 2; attempt++)
            assertEquals(
                    ReplyRouter.Code.INVALID_RESULT,
                    assertThrows(ReplyRouter.Rejected.class, () -> service.start(actor, invalid))
                            .code());
        assertEquals(2, calls.get());
        verify(provider, never()).start(any(), any(), any());
    }
}
