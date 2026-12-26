package com.cloume.maps.flexibleKanban.controller;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.view.PanelForPageView;
import com.cloume.maps.flexibleKanban.service.IPanelForPageService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/17-14:01
 */
@RestController
@Log4j2
@RequestMapping(value = "/panels")
@Api(tags = "槽位接口")
public class PanelController {

    @Autowired
    private com.cloume.maps.flexibleKanban.security.access.AppAccess access;
    @Autowired
    private com.cloume.maps.flexibleKanban.security.access.AppResources resources;

    @Autowired
    private IPanelForPageService panelForPageService;

    @GetMapping("")
    @ApiOperation(value = "panels列表")
    public RestResponse getListOrTree(@ApiParam("区分是客户端查询还是服务端查询的编码") @RequestParam int type,
                                      @ApiParam("list|tree") @RequestParam String view,
                                      @ApiParam("页面id") @RequestParam String id,
                                      @ApiParam("id类型，仅支持 page") @RequestParam String idType) {
        RestResponse response = panels(type, view, id, idType);
        if (access.controlled() && response.getResult() != null)
            filterInputs(response.getResult(), access.handlerScope(resources.page(id)), type == 1);
        return response;
    }

    private void filterInputs(Object value, com.cloume.maps.flexibleKanban.security.access.AppAccess.HandlerScope scope, boolean published) {
        if (value instanceof List<?> list) {
            for (Object child : list) filterInputs(child, scope, published);
        } else if (value instanceof PanelForPageView panel) {
            if (panel.getComponents() != null)
                for (int i = 0; i < panel.getComponents().size(); i++)
                    com.cloume.maps.flexibleKanban.handler.WidgetPorts.filter(scope, panel.getComponents().getJSONObject(i), published);
            filterInputs(panel.getChildren(), scope, published);
        }
    }

    private RestResponse panels(int type, String view, String id, String idType) {
        //客户端的查询
        if (type == 1) {
            if (idType.equals("page")) {
                if (view.equals("list")) {
                    //根据pageid查询出所有的panel模块
                    List<PanelForPageView> panel = panelForPageService.findListByPageIdVo(id);
                    List<PanelForPageView> panelList = new ArrayList<>();
                    //然后循环把Components里的参数拼接完成
                    for (PanelForPageView panelForPageView : panel) {
                        panelForPageView = withComponentNames(panelForPageView);
                        panelList.add(panelForPageView);
                    }
                    return RestResponse.good(panelList);
                } else if (view.equals("tree")) {
                    PanelForPageView panel = panelForPageService.findTreeByPageIdVo(id);
                    if (panel == null) {
                        return RestResponse.good(null);
                    }
                    JSONArray components = panel.getComponents();
                    PanelForPageView panelForPageView = new PanelForPageView();
                    //如果components的不是空的就直接拼接name值，else里说明这个panel下有子节点需要递归去拼接components下的name值
                    if (components.size() > 0) {
                        panelForPageView = withComponentNames(panel);
                        return RestResponse.good(panelForPageView);
                    } else {
                        JSONArray withComponentNamesDeep = withComponentNamesDeep(panel.getChildren());
                        panel.setChildren(withComponentNamesDeep);
                        return RestResponse.good(panel);
                    }
                }
            }
            return RestResponse.bad(-1, "查询异常");
        }

        //服务端的查询
        if (idType.equals("page")) {
            if (view.equals("list")) {
                //根据pageid查询出所有的panel模块
                List<PanelForPageView> panel = panelForPageService.findListByPageId(id);
                List<PanelForPageView> panelList = new ArrayList<>();
                //然后循环把Components里的参数拼接完成
                for (PanelForPageView panelForPageView : panel) {
                    panelForPageView = withComponentNames(panelForPageView);
                    panelList.add(panelForPageView);
                }
                return RestResponse.good(panelList);
            } else if (view.equals("tree")) {
                PanelForPageView panel = panelForPageService.findTreeByPageId(id);
                if (panel == null) {
                    return RestResponse.good(null);
                }
                JSONArray components = panel.getComponents();
                PanelForPageView panelForPageView = new PanelForPageView();
                //如果components的不是空的就直接拼接name值，else里说明这个panel下有子节点需要递归去拼接components下的name值
                if (components.size() > 0) {
                    panelForPageView = withComponentNames(panel);
                    return RestResponse.good(panelForPageView);
                } else {
                    JSONArray withComponentNamesDeep = withComponentNamesDeep(panel.getChildren());
                    panel.setChildren(withComponentNamesDeep);
                    return RestResponse.good(panel);
                }
            }
        }
        return RestResponse.bad(-1, "查询异常");
    }

    // 给本槽位 components 里没有 name 的元件补上「组件名+槽位编码_序号」
    public PanelForPageView withComponentNames(PanelForPageView panel) {
        JSONArray components = panel.getComponents();
        JSONArray componentArray = new JSONArray();
        if (components.size() > 0) {
            Integer childrenOrder = panel.getChildrenOrder();
            for (int i = 0; i < components.size(); i++) {
                // 直接在 JSONObject 上补 name，不再往 WidgetView 反序列化一遍：
                // 那一趟会丢 WidgetView 没声明的字段（曾丢过 listen），旧 fastjson 还会把 listens 的元素打成 null
                JSONObject widgetView = components.getJSONObject(i);
                //如果name值为null就拼接
                if (widgetView.getString("name") == null) {
                    String strCode = "";
                    if (childrenOrder != null) {
                        String code = panel.getCode();
                        strCode = code.substring(code.split("_")[0].length());
                    } else {
                        strCode = "0";
                    }
                    String componentName = widgetView.getString("componentName");
                    widgetView.put("name", componentName + strCode + "_" + i);
                }
                componentArray.add(widgetView);
            }
        }
        return new PanelForPageView(panel.getId(), panel.getName(),
                panel.getCode(), panel.getPageId(), panel.getParentCode(),
                panel.getChildrenOrder(), panel.getChildren(), componentArray,
                panel.getStyles(), panel.getRoutedEvent(), panel.getExtensions());
    }


    // 递归对整棵子树做 withComponentNames
    public JSONArray withComponentNamesDeep(JSONArray childrens) {
        JSONArray childrenArray = new JSONArray();
        PanelForPageView panelForPageView1 = new PanelForPageView();
        for (int i = 0; i < childrens.size(); i++) {
            // 子节点是 service 直接放进来的 PanelForPageView 实例；不再 toJSONString → parseObject 绕一圈
            // （旧 fastjson 那一趟会把 components[].listens 的元素打成 null）
            Object child = childrens.get(i);
            PanelForPageView panelForPageView = child instanceof PanelForPageView
                    ? (PanelForPageView) child
                    : JSONObject.parseObject(JSONObject.toJSONString(child), PanelForPageView.class);
            if (panelForPageView.getChildren().size() > 0) {
                JSONArray withComponentNamesDeep = withComponentNamesDeep(panelForPageView.getChildren());
                panelForPageView1 = withComponentNames(panelForPageView);
                panelForPageView1.setChildren(withComponentNamesDeep);
                childrenArray.add(panelForPageView1);
            } else {
                panelForPageView1 = withComponentNames(panelForPageView);
                childrenArray.add(panelForPageView1);
            }
        }
        return childrenArray;
    }
}
