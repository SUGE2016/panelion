package com.cloume.maps.flexibleKanban.controller;

import com.alibaba.fastjson.JSON;
import com.cloume.maps.flexibleKanban.response.PagingRestResponse;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.*;
import com.cloume.maps.flexibleKanban.model.client.AppClient;
import com.cloume.maps.flexibleKanban.service.AppPackService;
import com.cloume.maps.flexibleKanban.service.IAppService;
import com.cloume.maps.flexibleKanban.service.IPageService;
import com.cloume.maps.flexibleKanban.service.IPanelForPageService;
import com.cloume.maps.flexibleKanban.service.IPanelWidgetRelationService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.net.URLEncoder;
import java.util.List;
import java.util.Map;

/**
 * @ClassName AppController
 * @Description
 * @Author gyy
 * @Date 2022/9/28 15:15
 */

@Slf4j
@RestController
@RequestMapping("/app")
@Api(tags = "app")
public class AppController {
    @Autowired
    private IAppService appService;

    @Autowired
    private com.cloume.maps.flexibleKanban.handler.HandlerRegistry handlers;

    @Autowired
    private com.cloume.maps.flexibleKanban.security.access.AppAccess access;

    @Autowired
    private com.cloume.maps.flexibleKanban.dao.PageRouteClientRepository publishedRoutes;

    @Autowired
    private AppPackService appPackService;

    @Autowired
    private IPageService pageService;

    @Autowired
    private IPanelForPageService panelForPageService;

    @Autowired
    private IPanelWidgetRelationService panelWidgetRelationService;


    @PostMapping("")
    @ApiOperation(value = "创建app")
    public RestResponse<?> createApp(@ApiParam("页面参数") @RequestBody App body) {
        if (null == body) {
            log.warn("Parameter null. body={}", body);
            return RestResponse.bad(-401, "参数为空", null);
        }
        return appService.createApp(body);
    }


    @DeleteMapping("")
    @ApiOperation(value = "删除app")
    public RestResponse<?> deleteApp(@ApiParam(value = "id") @RequestParam String appId) {
        if (null == appId || appId.isEmpty()) {
            log.warn("无效参数.,appId={}", appId);
            return RestResponse.bad(-402, "无效参数", null);
        }
        App app = appService.find(appId);
        if (app != null) {
            appService.delete(app);
            //删除app同时需要删除和app相关的page及app和page之间的路由关系
            List<MapsPage> pageList = pageService.queryByappId(appId);
            //循环删除page
            if (pageList.size() > 0) {
                for (MapsPage page : pageList) {
                    List<PanelForPage> panelForPageList = appService.findAllPanelByPageId(page.getId());//删除page下的panel
                    if (panelForPageList.size() > 0) {
                        for (PanelForPage panelForPage : panelForPageList) {
                            List<PanelWidgetRelation> panelWidgetRelationList = appService.findAllWidgetByPanelId(panelForPage.getId());//查询panel下的widget
                            if (panelWidgetRelationList.size() > 0) {
                                for (PanelWidgetRelation panelWidgetRelation : panelWidgetRelationList) {
                                    panelWidgetRelationService.delete(panelWidgetRelation);
                                }
                            }
                            panelForPageService.delete(panelForPage);
                        }
                    }
                    pageService.delete(page);
                    List<PageRoute> pageRouteList = pageService.queryByappIdandpageId(appId, page.getId());
                    //删除app和page之间的路由关系
                    if (pageRouteList.size() > 0) {
                        for (PageRoute pageRoute : pageRouteList) {
                            pageService.deletePageRoute(pageRoute);
                        }
                    }
                }
            }
            //删除服务端app相关数据
            appService.deleteAppVoResult(appId);
            log.info("删除app" + app.getName() + "成功");
        } else {
            return RestResponse.bad(-400, "删除app失败");
        }
        return RestResponse.good("ok");
    }

    @PutMapping("")
    @ApiOperation(value = "修改app")
    public RestResponse<?> updateApp(@ApiParam(value = "id") @RequestParam String appId, @ApiParam(value = "app参数") @RequestBody App body,
                                     @RequestParam(required = false) Long expectedVersion) {
        if (null == appId || appId.isEmpty()) {
            log.warn("无效参数.,appId={}", appId);
            return RestResponse.bad(-402, "无效参数", null);
        }
        return appService.updateApp(appId, body, expectedVersion);
    }

    @GetMapping("/list")
    @ApiOperation(value = "查询app页面列表")
    public PagingRestResponse<?> getappList(@RequestParam(defaultValue = "false") Boolean isRemoved,
                                            @RequestParam(defaultValue = "false") Boolean isRelease,
                                            @RequestParam(defaultValue = "0") int type,
                                            @RequestParam(defaultValue = "") String appType,
                                            @RequestParam(defaultValue = "") String name,
                                            @RequestParam(defaultValue = "10") int size,
                                            @RequestParam(defaultValue = "0") int page) {
        log.info("app页面列表name参数：" + name);
        try {
            //type为1代表客户端查询
            if (type == 1) {
                Page<AppClient> appList = appService.findAppVolist(isRemoved, isRelease, name, page, size,appType);
                appList = appList.map(app -> {
                    if (app.getHomeUrl() == null || !access.hiddenPages(app.getId()).contains(app.getHomeUrl())) return app;
                    AppClient visible = new AppClient();
                    org.springframework.beans.BeanUtils.copyProperties(app, visible);
                    visible.setHomeUrl(null);
                    return visible;
                });
                for (AppClient appClient : appList) {
                    if (StringUtils.isNotEmpty(appClient.getStatsString())) {
                        appClient.setStats(JSON.parseObject(appClient.getStatsString()));
                    }
                }
                return PagingRestResponse.good(appList.getContent(), appList.getTotalElements());
            }
            //服务端的查询
            Page<App> appList = appService.list(isRemoved, isRelease, name, page, size,appType);
            for (App app : appList) {
                if (StringUtils.isNotEmpty(app.getStatsString())) {
                    app.setStats(JSON.parseObject(app.getStatsString()));
                }
            }
            log.info("查询app列表成功");
            return PagingRestResponse.good(appList.getContent(), appList.getTotalElements());
        } catch (Exception e) {
            log.error("查询app列表失败,message: {}", e.getMessage());
            return PagingRestResponse.result(-400, "查询app页面列表失败", null);
        }
    }


    @GetMapping("/event")
    @ApiOperation(value = "回显路由事件")
    public RestResponse<?> queryPageRoute(@RequestParam(defaultValue = "false") boolean published, @ApiParam(value = "appId") @RequestParam String appId,
                                          @ApiParam(value = "pageId") @RequestParam String pageId,
                                          @ApiParam(value = "widgetId") @RequestParam(required = false) String widgetId,
                                          @ApiParam(value = "eventName") @RequestParam(required = false) String eventName,
                                          @RequestParam(defaultValue = "10") int size,
                                          @RequestParam(defaultValue = "0") int page) {
        if (published) {
            var scope = access.handlerScope(appId);
            var catalog = handlers.catalog();
            var allowed = catalog.allowedRefs(scope);
            java.util.List<com.alibaba.fastjson.JSONObject> rows = new java.util.ArrayList<>();
            for (com.cloume.maps.flexibleKanban.model.client.PageRouteClient route : publishedRoutes.findAllByAppIdAndFromPageId(appId, pageId)) {
                if (Boolean.TRUE.equals(route.getIsRemoved()) || !allowed.contains(route.getHandler())) continue;
                var handler = catalog.resolve(route.getHandler());
                if (widgetId != null && !widgetId.isEmpty() && !widgetId.equals(route.getWidgetId())) continue;
                if (eventName != null && !eventName.isEmpty() && !eventName.equals(route.getEventName())) continue;
                com.alibaba.fastjson.JSONObject value = new com.alibaba.fastjson.JSONObject();
                value.put("id", route.getId()); value.put("eventName", route.getEventName());
                value.put("handlerId", handler.getId());
                value.put("handler", "client".equals(handler.getExec()) ? handler.getName() : route.getHandler()); value.put("enabled", route.getEnabled());
                value.put("target", java.util.Map.of("appId",appId,"pageId",pageId,"widgetId",route.getWidgetId()));
                com.alibaba.fastjson.JSONObject config = JSON.parseObject(route.getDataString());
                if (config != null) config.remove("broadcastTargets");
                value.put("data",config==null?new com.alibaba.fastjson.JSONObject():config);
                value.put("scoped",config!=null && config.getJSONObject("outputs")!=null && !config.getJSONObject("outputs").isEmpty());
                rows.add(value);
            }
            return RestResponse.good(rows);
        }
        log.info("回显路由pageId参数：" + pageId);
        log.info("回显路由appId参数：" + appId);
        log.info("回显路由widgetId参数：" + widgetId);
        log.info("回显路由eventName参数：" + eventName);
        if (page > 0) {
            page--;
        }
        Page<PageRoute> PageRouteList = pageService.findPageRoute(appId, pageId, widgetId, eventName, page, size);
        for (PageRoute pageRoute : PageRouteList) {
            if (StringUtils.isNotEmpty(pageRoute.getTargetString())) {
                pageRoute.setTarget(JSON.parseObject(pageRoute.getTargetString()));
            }
            if (StringUtils.isNotEmpty(pageRoute.getDataString())) {
                pageRoute.setData(JSON.parseObject(pageRoute.getDataString()));
            }

        }

        log.info("查询page路由列表成功");
        return PagingRestResponse.good(PageRouteList.getContent(), PageRouteList.getTotalElements());
    }

    @PostMapping("/event")
    @ApiOperation(value = "编辑路由事件")
    public RestResponse<?> createdPageRoute(@ApiParam("页面参数") @RequestBody PageRoute body) {
        var scope = access.handlerScope(body.getTarget().getString("appId"));
        handlers.catalog().require(scope, body.getHandler());
        PageRoute pageRoute = pageService.createdPageRoute(body);
        //修改了page后App的新版本状态改为true
        App app = appService.find(pageRoute.getAppId());
        if (app.getReleaseVersion() > 0 && app.getIsRelease()) {
            app.setIsNewVersion(true);
            appService.save(app);
        }
        log.info("保存page路由成功");
        return RestResponse.good(pageRoute);
    }

    @DeleteMapping("/event")
    @ApiOperation(value = "删除路由事件")
    public RestResponse<?> deletePageRoute(String id) {
        return pageService.deleteByPageRouteId(id);
    }

    @GetMapping("/package")
    @ApiOperation(value = "下载应用包")
    public void downloadPackage(@RequestParam String appId, HttpServletResponse response) throws Exception {
        try {
            byte[] body = appPackService.buildPackage(appId);
            String filename = URLEncoder.encode(appPackService.packageFileName(appId), "UTF-8").replace("+", "%20");
            response.setContentType("application/zip");
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + filename);
            response.getOutputStream().write(body);
        } catch (IllegalArgumentException e) {
            response.setStatus(400);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(JSON.toJSONString(RestResponse.bad(-400, e.getMessage())));
        }
    }

    @PostMapping("/package")
    @ApiOperation(value = "导入应用包")
    public RestResponse<?> importPackage(@RequestParam("file") MultipartFile file) {
        try {
            return appPackService.importPackage(file);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (IllegalArgumentException e) {
            return RestResponse.bad(-400, e.getMessage());
        } catch (Exception e) {
            log.error("导入应用包失败", e);
            return RestResponse.bad(-400, "导入失败");
        }
    }

    @PostMapping("/publishApp")
    @ApiOperation(value = "发布App")
    public RestResponse<?> publishApp(@RequestBody Map<String, Object> body) {
        if (body.isEmpty() || body.get("id") == null) {
            return RestResponse.bad(-402, "无效参数", null);
        }
        return appService.publishApp(body.get("id").toString());
    }
}
