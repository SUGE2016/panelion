package com.cloume.maps.flexibleKanban.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ContentDisposition;
import org.springframework.util.StreamUtils;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import com.cloume.maps.flexibleKanban.config.S3Config;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.response.PagingRestResponse;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.handler.EventResult;
import com.cloume.maps.flexibleKanban.model.*;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import com.cloume.maps.flexibleKanban.service.*;
import com.cloume.maps.flexibleKanban.service.Impl.WidgetZipImportService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-16:29
 */
@RestController
@RequestMapping(value = "/widgets")
@Api(tags = "小组件")
public class WidgetController {

    @Autowired
    private IWidgetService widgetService;

    @Autowired
    private com.cloume.maps.flexibleKanban.security.access.AppAccess access;
    @Autowired
    private com.cloume.maps.flexibleKanban.security.access.AppResources resources;

    private void checkLocal(PanelWidgetRelation row, JSONObject data) {
        if (access.controlled() && data != null && data.containsKey("localInputs"))
            com.cloume.maps.flexibleKanban.handler.WidgetPorts.require(
                access.handlerScope(resources.panel(row.getPanelId())), widgetService.find(row.getWidgetId()), data);
    }

    @Autowired
    private S3Config s3;

    @Autowired
    private WidgetZipImportService widgetZipImportService;

    @Autowired
    private IAppService appService;

    @Autowired
    private IPageService pageService;

    @Autowired
    private IPanelWidgetRelationService panelWidgetRelationService;

    @Autowired
    private IPanelForPageService panelForPageService;

    @GetMapping("")
    @ApiOperation(value = "小组件清单")
    public RestResponse<?> getWidgets(@RequestParam(defaultValue = "") String group) {
        List<Widget> widgets = widgetService.findByGroup(group);
        JSONArray result = new JSONArray();
        Map<String, Integer> groupNames = new HashMap<>();
        for (Widget widget : widgets) {
            if (groupNames.containsKey(widget.getGroupName())) {
                JSONObject jsonObject = result.getJSONObject(groupNames.get(widget.getGroupName()));
                JSONArray jsonArray = jsonObject.getJSONArray("componentData");
                widget.setStyles(JSON.parseObject(widget.getStylesString()));
                widget.setProperties(JSON.parseObject(widget.getPropertiesString()));
                widget.setControls(JSON.parseObject(widget.getControlsString()));
                widget.setOptions(JSON.parseArray(widget.getOptionsString()));
                widget.setNavcomponent(JSON.parseObject(widget.getNavcomponentString()));
                jsonArray.add(widget);
            } else {
                JSONObject jsonObject = new JSONObject();
                jsonObject.put("id", result.size());
                jsonObject.put("name", widget.getGroupName());
                jsonObject.put("comment", "组件备注");
                JSONArray jsonArray = new JSONArray();
                widget.setStyles(JSON.parseObject(widget.getStylesString()));
                widget.setProperties(JSON.parseObject(widget.getPropertiesString()));
                widget.setControls(JSON.parseObject(widget.getControlsString()));
                widget.setOptions(JSON.parseArray(widget.getOptionsString()));
                widget.setNavcomponent(JSON.parseObject(widget.getNavcomponentString()));
                jsonArray.add(widget);
                jsonObject.put("componentData", jsonArray);
                groupNames.put(widget.getGroupName(), result.size());
                result.add(jsonObject);
            }
        }
        return RestResponse.good(result);
    }

    @GetMapping("/list/{groupId}")
    @ApiOperation(value = "组内小组件清单")
    public RestResponse<?> getWidgetByGroupId(@PathVariable String groupId) {
        List<Widget> widgets = widgetService.findByGroupName(groupId);
        JSONArray result = new JSONArray();
        for (Widget widget : widgets) {
            widget.setStyles(JSON.parseObject(widget.getStylesString()));
            widget.setProperties(JSON.parseObject(widget.getPropertiesString()));
            widget.setControls(JSON.parseObject(widget.getControlsString()));
            widget.setOptions(JSON.parseArray(widget.getOptionsString()));
            widget.setNavcomponent(JSON.parseObject(widget.getNavcomponentString()));
            result.add(widget);
        }
        return RestResponse.good(result);
    }

    @GetMapping("/list")
    @ApiOperation(value = "小组件列表")
    public PagingRestResponse<?> list(@RequestParam(defaultValue = "") String name, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size) {
        Page<Widget> widgets = widgetService.list(name, page - 1, size);
        return PagingRestResponse.good(widgets.getContent(), widgets.getTotalElements());
    }

    @GetMapping("/{widgetId}")
    @ApiOperation(value = "小组件详情")
    public RestResponse getWidget(@ApiParam("小组件id") @PathVariable(name = "widgetId") String widgetId) {
        Widget widget = widgetService.find(widgetId);
        return RestResponse.good(widget);
    }

    @GetMapping("/download/{widgetId}")
    @ApiOperation(value = "下载小组件")
    public ResponseEntity<byte[]> download(
            @ApiParam("小组件id") @PathVariable(name = "widgetId") String widgetId) throws Exception {
        Widget widget = widgetService.find(widgetId);
        if (widget == null) {
            return ResponseEntity.notFound().build();
        }
        String src = widget.getSrc();
        if (src == null || !src.matches("/file/(script|image|zip)\\?fileName=.+")) {
            return ResponseEntity.badRequest().build();
        }
        int separator = src.indexOf("?fileName=");
        String type = src.substring("/file/".length(), separator);
        String key = src.substring(separator + "?fileName=".length());
        byte[] bytes;
        if (key.startsWith(type + "/")) {
            try (InputStream input = s3.getFileInputStream(key)) {
                bytes = StreamUtils.copyToByteArray(input);
            }
        } else {
            // Legacy uploads store a single filename in the local type directory.
            if (key.contains("/") || key.contains("\\") || key.equals("..")) {
                return ResponseEntity.badRequest().build();
            }
            Path directory = Paths.get(type).toAbsolutePath().normalize();
            Path file = directory.resolve(key).normalize();
            if (!Files.isRegularFile(file)) {
                return ResponseEntity.notFound().build();
            }
            if (!file.toRealPath().startsWith(directory.toRealPath())) {
                return ResponseEntity.badRequest().build();
            }
            bytes = Files.readAllBytes(file);
        }
        String filename = key.substring(key.lastIndexOf('/') + 1);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.builder("attachment")
                                .filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(bytes);
    }

    @PostMapping("/import")
    @ApiOperation(value = "从已上传的 zip 对象拆成单个 widget js")
    public RestResponse<?> importWidgets(@RequestBody JSONObject body) {
        try {
            return RestResponse.good(widgetZipImportService.importFromSrc(
                    body.getString("src"),
                    body.getString("groupName")));
        } catch (IllegalArgumentException e) {
            return RestResponse.bad(-40003, e.getMessage());
        } catch (Exception e) {
            return RestResponse.bad(-40003, "导入失败");
        }
    }

    @PostMapping("/create")
    @ApiOperation(value = "创建小组件")
    public RestResponse createWidget(@ApiParam("小组件参数") @RequestBody Widget body) {
        try {
            widgetService.save(body);
            return RestResponse.good(body);
        } catch (Exception e) {
            return RestResponse.bad(-40001, "创建失败");
        }
    }

    @DeleteMapping("")
    @ApiOperation(value = "删除小组件")
    public RestResponse<?> deleteWidget(@ApiParam(value = "widgetId") @RequestParam String widgetId) {
        Widget widget = widgetService.find(widgetId);
        if (widget != null) {
            widgetService.delete(widget);
        } else {
            return RestResponse.bad(-40002, "未查找到指定小组件");
        }
        return RestResponse.good("ok");
    }

    @PutMapping("/update")
    @ApiOperation(value = "修改小组件信息")
    public RestResponse<?> modifyWidget(@ApiParam(value = "小组件id") @RequestParam String widgetId, @ApiParam(value = "小组件参数") @RequestBody Widget body) {
        Widget widget = widgetService.find(widgetId);
        if (widget != null) {
            body.setStylesString(body.getStylesString());
            body.setNavcomponentString(body.getNavcomponent().toJSONString());
            body.setControlsString(body.getControls().toJSONString());
            body.setOptionsString(body.getOptions().toJSONString());
            body.setPropertiesString(body.getProperties().toJSONString());
            widget = (Widget) widget.update(body);
            widgetService.save(widget);
        } else {
            return RestResponse.bad(-40002, "未查找到指定地图");
        }
        return RestResponse.good(widget);
    }

    @PostMapping("")
    @ApiOperation(value = "创建小组件关系")
    public RestResponse createRelation(@ApiParam("小组件参数") @RequestBody PanelWidgetRelation body) {
        checkLocal(body, body.getData());
        checkLocal(body, JSON.parseObject(body.getDataString()));
        try {
            panelWidgetRelationService.save(body);
            addNewWidget(body);
            //创建小组件关系后App的新版本状态改为true
            PanelForPage panelForPage = panelForPageService.find(body.getPanelId());
            MapsPage mapsPage = pageService.find(panelForPage.getPageId());
            App app = appService.find(mapsPage.getAppId());
            setAppIsNewVersionisTrue(app);
            return RestResponse.good(body);
        } catch (Exception e) {
            e.printStackTrace();
            return RestResponse.bad(-40001, "创建失败");
        }
    }

    public  void  setAppIsNewVersionisTrue(App app){
        if (app.getReleaseVersion() > 0 && app.getIsRelease()) {
            app.setIsNewVersion(true);
            appService.save(app);
        }
    }

    @PutMapping("")
    @ApiOperation(value = "修改小组件关系")
    public RestResponse<?> modifyRelation(@ApiParam(value = "小组件关系参数") @RequestBody PanelWidgetRelation body) {
        Map<String, Object> map = body.getData();
        PanelWidgetRelation panelWidgetRelation = panelWidgetRelationService.find(body.getWidgetId());

        if (panelWidgetRelation != null) {
            checkLocal(panelWidgetRelation, body.getData());
            removeWidget(panelWidgetRelation);
            if (body.getData().size() > 0) {
                JSONObject jsonObject = body.getData();
                JSONObject saveData = JSON.parseObject(panelWidgetRelation.getDataString());
                for (String key : jsonObject.keySet()) {
                    if (saveData.containsKey(key)) {
                        saveData.replace(key, jsonObject.get(key));
                    } else {
                        saveData.put(key, jsonObject.get(key));
                    }
                }
                panelWidgetRelation.setDataString(saveData.toJSONString());
            }
            panelWidgetRelation.setPanelId(body.getPanelId());
            panelWidgetRelation.setIndex(body.getIndex());
            addNewWidget(panelWidgetRelation);
            panelWidgetRelationService.save(panelWidgetRelation);
            //修改name值
            if (map.get("widgetName") != null) {
                String name = map.get("widgetName").toString();
                panelWidgetRelationService.updateName(name, body.getWidgetId());
            }
            //修改小组件关系后App的新版本状态改为true
            PanelForPage panelForPage = panelForPageService.find(body.getPanelId());
            MapsPage mapsPage = pageService.find(panelForPage.getPageId());
            App app = appService.find(mapsPage.getAppId());
            setAppIsNewVersionisTrue(app);
        } else {
            return RestResponse.bad(-40002, "未查找到指定关系");
        }
        return RestResponse.good(panelWidgetRelation);
    }

    @DeleteMapping("/delete")
    @ApiOperation(value = "删除小组件关系")
    public RestResponse<?> deleteWidgetRelation(@ApiParam(value = "widgetRelationId") @RequestParam String widgetRelationId) {
        PanelWidgetRelation panelWidgetRelation = panelWidgetRelationService.find(widgetRelationId);
        String panelId = panelWidgetRelation.getPanelId();
        if (panelWidgetRelation != null) {
            removeWidget(panelWidgetRelation);
            panelWidgetRelationService.delete(panelWidgetRelation);
            PageRoute pageRoute = pageService.queryBywidgetId(widgetRelationId, panelId);
            if (pageRoute != null) {
                pageService.deletePageRoute(pageRoute);
            }
            //删除小组件关系后App的新版本状态改为true
            PanelForPage panelForPage = panelForPageService.find(panelWidgetRelation.getPanelId());
            MapsPage mapsPage = pageService.find(panelForPage.getPageId());
            App app = appService.find(mapsPage.getAppId());
            setAppIsNewVersionisTrue(app);
        } else {
            return RestResponse.bad(-40002, "未查找到指定关系");
        }
        return RestResponse.good("ok");
    }

    @PostMapping("/event")
    @ApiOperation(value = "提交事件")
    public RestResponse commitEvent(@ApiParam("事件参数") @RequestBody EventVo eventVo) {
        if(eventVo.getTimestamp()==null || StringUtils.isEmpty(eventVo.getEventId())
                || StringUtils.isEmpty(eventVo.getEventName())
                || StringUtils.isEmpty(eventVo.getInstanceId())
                || StringUtils.isEmpty(eventVo.getTarget().getWidgetId())
                || StringUtils.isEmpty(eventVo.getTarget().getAppId())
                || StringUtils.isEmpty(eventVo.getTarget().getPageId()) ){
            return RestResponse.bad(-1,"参数不完整");
        }
        int result = widgetService.commitEvent(eventVo);
        if(result == EventResult.BINDING_MISSING){
            return RestResponse.bad(EventResult.BINDING_MISSING, "未找到事件绑定");
        }
        if(result == EventResult.HANDLER_MISSING){
            return RestResponse.bad(EventResult.HANDLER_MISSING, "未找到事件绑定的 handler");
        }
        if(result == EventResult.EXECUTE_FAILED){
            return RestResponse.bad(EventResult.EXECUTE_FAILED, "事件处理失败");
        }
        return RestResponse.good("OK");
    }

    private void addNewWidget(PanelWidgetRelation panelWidgetRelation) {
        PanelForPage panel = panelForPageService.find(panelWidgetRelation.getPanelId());
        //更新panel中组件顺序队列
        List<String> componentIds = new ArrayList<>(Arrays.asList(panel.getComponentIds().split(",")));
        if (CollectionUtils.isEmpty(componentIds)) {
            panel.setComponentIds(panelWidgetRelation.getId());
        } else {
            if (panelWidgetRelation.getIndex() == 0) {
                panel.setComponentIds(panelWidgetRelation.getId() + "," + panel.getComponentIds());
            } else if (panelWidgetRelation.getIndex() == componentIds.size()) {
                panel.setComponentIds(panel.getComponentIds() + "," + panelWidgetRelation.getId());
            } else {
                StringBuilder stringBuilder = new StringBuilder();
                stringBuilder.append(componentIds.get(0));
                for (int i = 1; i < componentIds.size(); i++) {
                    if (i == panelWidgetRelation.getIndex()) {
                        stringBuilder.append(",").append(panelWidgetRelation.getId());
                    }
                    stringBuilder.append(",").append(componentIds.get(i));
                }
                panel.setComponentIds(stringBuilder.toString());
            }
        }
        panelForPageService.save(panel);
    }

    private void removeWidget(PanelWidgetRelation panelWidgetRelation) {
        PanelForPage panel = panelForPageService.find(panelWidgetRelation.getPanelId());
        //更新原panel中的组件顺序
        List<String> componentIds = new ArrayList<>(Arrays.asList(panel.getComponentIds().split(",")));
        String id = panelWidgetRelation.getId();
        if (componentIds.contains(id)) {
            componentIds.remove(id);
            StringBuilder stringBuilder = new StringBuilder();
            if (!CollectionUtils.isEmpty(componentIds)) {
                stringBuilder.append(componentIds.get(0));
                for (int i = 1; i < componentIds.size(); i++) {
                    stringBuilder.append(",").append(componentIds.get(i));
                }
            }
            panel.setComponentIds(stringBuilder.toString());
            panelForPageService.save(panel);
        }
    }
}
