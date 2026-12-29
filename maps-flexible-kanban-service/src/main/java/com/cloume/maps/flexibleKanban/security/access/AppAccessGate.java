package com.cloume.maps.flexibleKanban.security.access;

import static com.cloume.maps.flexibleKanban.security.access.AppAccess.Operation.*;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.license.LicenseGate;
import com.cloume.maps.flexibleKanban.model.*;

import jakarta.servlet.http.*;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.*;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.*;
import org.springframework.web.servlet.config.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Type;
import java.util.*;

/**
 * Keeps compatibility in shared mode; controlled mode explicitly guards each legacy entry point.
 */
@ControllerAdvice
public class AppAccessGate extends RequestBodyAdviceAdapter
        implements HandlerInterceptor, WebMvcConfigurer {
    private final AppAccess access;
    private final AppResources resources;
    private final LicenseGate license;

    public AppAccessGate(AppAccess access, AppResources resources, LicenseGate license) {
        this.access = access;
        this.resources = resources;
        this.license = license;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        if (!(handler instanceof HandlerMethod method)) return true;
        if (authoring(method, req)) license.requireCreator();
        if (access.controlled()) {
            boolean body =
                    Arrays.stream(method.getMethodParameters())
                            .anyMatch(p -> p.hasParameterAnnotation(RequestBody.class));
            if (!body)
                check(
                        method.getBeanType().getSimpleName(),
                        method.getMethod().getName(),
                        req,
                        null);
        }
        return true;
    }

    private static boolean authoring(HandlerMethod handler, HttpServletRequest request) {
        String method = handler.getMethod().getName();
        boolean write = !Set.of("GET", "HEAD", "OPTIONS").contains(request.getMethod());
        return switch (handler.getBeanType().getSimpleName()) {
            case "PanelForPageController",
                    "AuthoringController",
                    "DraftWorkflowController",
                    "WorkflowReleaseController" ->
                    true;
            case "AppAccessController" -> method.equals("editor") || method.equals("handlers");
            case "ScopedWorkflowController" -> method.equals("delegate");
            case "PageController", "PanelController" ->
                    write
                            || (Set.of("getPages", "getListOrTree").contains(method)
                                    && !"1".equals(request.getParameter("type")));
            case "WidgetController" -> write && !method.equals("commitEvent");
            case "AppController",
                    "FileController",
                    "AppAttachmentController",
                    "WidgetGroupController",
                    "ThemeController" ->
                    write;
            default -> false;
        };
    }

    @Override
    public boolean supports(MethodParameter p, Type t, Class<? extends HttpMessageConverter<?>> c) {
        return access.controlled();
    }

    @Override
    public Object afterBodyRead(
            Object body,
            HttpInputMessage msg,
            MethodParameter p,
            Type t,
            Class<? extends HttpMessageConverter<?>> c) {
        check(p.getContainingClass().getSimpleName(), p.getMethod().getName(), request(), body);
        return body;
    }

    @Override
    public Object handleEmptyBody(
            Object body,
            HttpInputMessage msg,
            MethodParameter p,
            Type t,
            Class<? extends HttpMessageConverter<?>> c) {
        check(p.getContainingClass().getSimpleName(), p.getMethod().getName(), request(), body);
        return body;
    }

    private HttpServletRequest request() {
        return ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes())
                .getRequest();
    }

    private String id(HttpServletRequest request, String name) {
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        Object value = variables instanceof Map<?, ?> map ? map.get(name) : null;
        return value == null ? request.getParameter(name) : value.toString();
    }

    private void app(String id, AppAccess.Operation op) {
        access.require(id, op);
    }

    private String page(String id, AppAccess.Operation op) {
        String app = resources.page(id);
        app(app, op);
        if (op == read && access.hiddenPages(app).contains(id)) AppAccess.deny();
        return app;
    }

    private String panel(String id) {
        String app = resources.panel(id);
        app(app, edit);
        return app;
    }

    private void same(String one, String two) {
        AppResources.same(one, two);
    }

    private void noId(String id) {
        if (id != null && !id.isBlank()) AppAccess.deny();
    }

    void check(String controller, String method, HttpServletRequest req, Object body) {
        if (Set.of("AuthController", "AuthSsoFlowController", "BasicErrorController")
                .contains(controller)) return;
        // These endpoints implement their own per-operation authorization.
        if (Set.of(
                        "AppAccessController",
                        "ScopedWorkflowController",
                        "DraftWorkflowController",
                        "WorkflowReleaseController",
                        "AuthoringController",
                        "AppAttachmentController")
                .contains(controller)) return;
        if (access.admin()) return;
        boolean get = "GET".equals(req.getMethod());
        if (Set.of("NavController", "ConfigController", "ViewerShellEmbedController")
                        .contains(controller)
                && get) return;
        if (controller.equals("UserController")) {
            UserInfo user = resources.users.findByUserName(access.current().getName());
            if (user == null || !Objects.equals(user.getId(), id(req, "userID"))) AppAccess.deny();
            return;
        }
        if (controller.equals("AppController")) {
            switch (method) {
                case "getappList":
                    return; // Filtered before pagination by AppServiceImpl.
                case "createApp", "importPackage":
                    access.requireAdmin();
                    return;
                case "deleteApp":
                    app(id(req, "appId"), manage);
                    return;
                case "updateApp":
                    {
                        String appId = id(req, "appId");
                        app(appId, edit);
                        App old =
                                resources
                                        .apps
                                        .findById(AppResources.required(appId))
                                        .orElseThrow(AppResources::missing);
                        App replacement = (App) body;
                        if (!Objects.equals(old.getIsRelease(), replacement.getIsRelease()))
                            app(appId, publish);
                        if (replacement.getHomeUrl() != null && !replacement.getHomeUrl().isBlank())
                            same(appId, resources.page(replacement.getHomeUrl()));
                        return;
                    }
                case "publishApp":
                    app(Objects.toString(((Map<?, ?>) body).get("id"), null), publish);
                    return;
                case "downloadPackage":
                    access.requireAdmin();
                    return;
                case "queryPageRoute":
                    {
                        String appId = id(req, "appId");
                        app(appId, read);
                        same(appId, page(id(req, "pageId"), read));
                        return;
                    }
                case "createdPageRoute":
                    {
                        PageRoute route = (PageRoute) body;
                        String appId = route.getTarget().getString("appId");
                        app(appId, edit);
                        same(appId, resources.page(route.getTarget().getString("pageId")));
                        if (route.getId() != null && !route.getId().isBlank())
                            same(appId, resources.route(route.getId()));
                        if (route.getPanelId() != null && !route.getPanelId().isBlank())
                            same(appId, resources.panel(route.getPanelId()));
                        return;
                    }
                case "deletePageRoute":
                    app(resources.route(id(req, "id")), edit);
                    return;
                default:
                    AppAccess.deny();
            }
        }
        if (controller.equals("PageController")) {
            switch (method) {
                case "getPages":
                    app(id(req, "appId"), read);
                    return;
                case "getPage":
                    page(id(req, "pageId"), read);
                    return;
                case "getPanel":
                    same(page(id(req, "pageId"), read), resources.panel(id(req, "panelId")));
                    return;
                case "createPage":
                    {
                        MapsPage value = (MapsPage) body;
                        noId(value.getId());
                        app(value.getAppId(), edit);
                        return;
                    }
                case "modifyPage":
                    {
                        String old = page(id(req, "pageId"), edit);
                        same(old, ((MapsPage) body).getAppId());
                        return;
                    }
                case "recoverPage", "deletePage":
                    page(id(req, "pageId"), edit);
                    return;
                default:
                    AppAccess.deny();
            }
        }
        if (controller.equals("PanelController") && method.equals("getListOrTree")) {
            if (!"page".equals(id(req, "idType"))) AppAccess.deny();
            page(id(req, "id"), read);
            return;
        }
        if (controller.equals("PanelForPageController")) {
            String old = panel(id(req, "panel-id"));
            if (body instanceof PanelForPage value) same(old, resources.page(value.getPageId()));
            if (body instanceof JSONObject value && value.getString("otherId") != null)
                same(old, resources.panel(value.getString("otherId")));
            if (Set.of("updatePanel", "splitPanel", "mergePanel", "insertPanel", "removePanel")
                    .contains(method)) return;
            AppAccess.deny();
        }
        if (controller.equals("WidgetController")) {
            if (get) return; // Catalog entries are shared, distinct from page instances.
            switch (method) {
                case "createRelation":
                    {
                        PanelWidgetRelation value = (PanelWidgetRelation) body;
                        noId(value.getId());
                        panel(value.getPanelId());
                        return;
                    }
                case "modifyRelation":
                    {
                        PanelWidgetRelation value = (PanelWidgetRelation) body;
                        String old = resources.widget(value.getWidgetId());
                        app(old, edit);
                        same(old, resources.panel(value.getPanelId()));
                        return;
                    }
                case "deleteWidgetRelation":
                    app(resources.widget(id(req, "widgetRelationId")), edit);
                    return;
                // v1 event execution lacks a trusted published binding and scoped reply context.
                default:
                    AppAccess.deny();
            }
        }
        if (controller.equals("FileController")
                && get
                && Set.of("download", "downloadScript", "getJS").contains(method)) {
            for (Widget widget : resources.catalog.findAll()) {
                if (Boolean.TRUE.equals(widget.getIsRemoved()) || widget.getSrc() == null) continue;
                try {
                    java.net.URI src = java.net.URI.create(widget.getSrc());
                    String path = src.getPath();
                    if (path.startsWith(req.getContextPath() + "/"))
                        path = path.substring(req.getContextPath().length());
                    String query = src.getRawQuery();
                    boolean sameQuery = Objects.equals(query, req.getQueryString());
                    if (query != null && query.startsWith("fileName=") && !query.contains("&")) {
                        sameQuery =
                                Objects.equals(
                                        java.net.URLDecoder.decode(
                                                query.substring(9),
                                                java.nio.charset.StandardCharsets.UTF_8),
                                        req.getParameter("fileName"));
                    }
                    if (path.equals(req.getServletPath()) && sameQuery) return;
                } catch (IllegalArgumentException invalid) {
                    /* Not a local catalog asset. */
                }
            }
        }
        if (Set.of("WidgetGroupController", "ThemeController").contains(controller) && get) return;
        // Unowned files, global v1 workflow history/SSE and unclassified mutation APIs require
        // admin.
        access.requireAdmin();
    }
}
