package com.cloume.maps.flexibleKanban.controller;

import com.alibaba.fastjson.JSON;
import com.cloume.maps.flexibleKanban.response.PagingRestResponse;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.*;
import com.cloume.maps.flexibleKanban.model.client.MapsPageClient;
import com.cloume.maps.flexibleKanban.service.*;
import com.alibaba.fastjson.JSONObject;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-16:28
 */
@Slf4j
@RestController
@RequestMapping(value = "/pages")
@Api(tags = "页面接口")
public class PageController {

    @Autowired
    private IPageService pageService;

    @Autowired
    private IAppService appService;

    @Autowired
    private IPanelForPageService panelForPageService;

    @Autowired
    private IPanelWidgetRelationService panelWidgetRelationService;

    @Value("${config.headstyles}")
    private String headStyles;

    private static final String ROOT_STYLES = "{\"border\":1,\"display\":\"flex\",\"height\":100,\"padding\":1,\"width\":100,\"flex_direction\":\"column\",\"justify_content\":\"flex-start\"}";
    private static final String LEAF_STYLES = "{\"border\":1,\"display\":\"flex\",\"height\":100,\"width\":100,\"overflow\":\"hidden\",\"padding_top\":0,\"padding_right\":0,\"padding_bottom\":0,\"padding_left\":0,\"flex_direction\":\"column\",\"justify_content\":\"flex-start\"}";

    @GetMapping("")
    @ApiOperation(value = "页面列表")
    public PagingRestResponse<?> getPages(@RequestParam(defaultValue = "false") Boolean isRemove,
                                          @RequestParam(defaultValue = "false") Boolean disableSelect,
                                          @RequestParam(defaultValue = "") String name,
                                          @RequestParam(defaultValue = "") String appId,
                                          @RequestParam(defaultValue = "0") int type,
                                          @RequestParam(defaultValue = "10") int size,
                                          @RequestParam(defaultValue = "0") int page) {
        //客户端查询
        if (type == 1) {
            Page<MapsPageClient> pageList = pageService.findMapsPageVolist(isRemove, disableSelect, name, appId, page, size);
            for (MapsPageClient mapsPageClient : pageList) {
                if (StringUtils.isNotEmpty(mapsPageClient.getOptionsString())) {
                    mapsPageClient.setOptions(JSON.parseObject(mapsPageClient.getOptionsString()));
                }
                if (StringUtils.isNotEmpty(mapsPageClient.getStylesString())) {
                    mapsPageClient.setStyles(JSON.parseObject(mapsPageClient.getStylesString()));
                }
                if (StringUtils.isNotEmpty(mapsPageClient.getNavcomponentString())) {
                    mapsPageClient.setNavcomponent(JSON.parseObject(mapsPageClient.getNavcomponentString()));
                }
            }
            return PagingRestResponse.good(pageList.getContent(), pageList.getTotalElements());
        }
        //服务端查询
        Page<MapsPage> pageList = pageService.list(isRemove, disableSelect, name, appId, page, size);
        for (MapsPage mapsPage : pageList) {
            if (StringUtils.isNotEmpty(mapsPage.getOptionsString())) {
                mapsPage.setOptions(JSON.parseObject(mapsPage.getOptionsString()));
            }
            if (StringUtils.isNotEmpty(mapsPage.getStylesString())) {
                mapsPage.setStyles(JSON.parseObject(mapsPage.getStylesString()));
            }
            if (StringUtils.isNotEmpty(mapsPage.getNavcomponentString())) {
                mapsPage.setNavcomponent(JSON.parseObject(mapsPage.getNavcomponentString()));
            }
        }
        return PagingRestResponse.good(pageList.getContent(), pageList.getTotalElements());
    }

    @GetMapping("/{pageId}")
    @ApiOperation(value = "页面详情")
    public RestResponse<?> getPage(@ApiParam("页面id") @PathVariable String pageId) {
        MapsPage page = pageService.find(pageId);
        return RestResponse.good(page);
    }

    @GetMapping("/{pageId}/panels/{panelId}")
    @ApiOperation(value = "页面指定panel")
    public RestResponse<?> getPanel(@ApiParam("页面Id") @PathVariable String pageId, @ApiParam("panelId") @PathVariable String panelId) {
        PanelForPage panel = panelForPageService.find(panelId);
        if (panel != null && Objects.equals(panel.getPageId(), pageId)) {
            return RestResponse.good(panel);
        }
        return RestResponse.bad(-1, "未找到指定槽位");
    }

    @PostMapping("")
    @ApiOperation(value = "创建页面")
    @Transactional
    public RestResponse<?> createPage(@ApiParam("页面参数") @RequestBody MapsPage body) {
        try {
            normalizePageJson(body);
            MapsPage mapsPage = pageService.save(body);
            String pageId = StringUtils.isNotBlank(mapsPage.getId()) ? mapsPage.getId() : body.getId();
            createDefaultPanels(pageId);
            setAppIsNewVersionisTrue(appService.find(mapsPage.getAppId()));
            return RestResponse.good(mapsPage);
        } catch (Exception e) {
            log.error("create page failed", e);
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return RestResponse.bad(-40001, "创建失败");
        }
    }

    public void setAppIsNewVersionisTrue(App app) {
        if (app != null && app.getReleaseVersion() != null && app.getReleaseVersion() > 0
                && Boolean.TRUE.equals(app.getIsRelease())) {
            app.setIsNewVersion(true);
            appService.save(app);
        }
    }

    @PutMapping("")
    @ApiOperation(value = "修改页面信息")
    @Transactional
    public RestResponse<?> modifyPage(@ApiParam(value = "页面id") @RequestParam String pageId, @ApiParam(value = "区域参数") @RequestBody MapsPage body) {
        MapsPage page = pageService.find(pageId);
        if (page != null) {
            normalizePageJson(body);
            page = (MapsPage) page.update(body);
            page.setOptionsString(page.getOptions().toJSONString());
            pageService.save(page);
            if (panelForPageService.findTreeByPageId(page.getId()) == null) {
                createDefaultPanels(page.getId());
            }
            setAppIsNewVersionisTrue(appService.find(page.getAppId()));
        } else {
            return RestResponse.bad(-40002, "未查找到指定地图");
        }
        return RestResponse.good(page);
    }

    private void normalizePageJson(MapsPage body) {
        if (body.getStyles() == null) {
            body.setStyles(new JSONObject());
        }
        if (body.getOptions() == null) {
            body.setOptions(new JSONObject());
        }
        if (body.getNavcomponent() == null) {
            body.setNavcomponent(new JSONObject());
        }
        body.setStylesString(body.getStyles().toJSONString());
        body.setOptionsString(body.getOptions().toJSONString());
        body.setNavcomponentString(body.getNavcomponent().toJSONString());
    }

    /**
     * 新页面默认槽位树：根容器 + 一个占满整页的叶子槽位 + 一个「后台」虚拟槽位（页面级元件）。
     * 根不能直接当叶子：Creator / Viewer 只渲染非虚拟子槽位，根下若只有「后台」会空白。
     */
    private void createDefaultPanels(String pageId) {
        if (StringUtils.isBlank(pageId)) {
            return;
        }
        PanelForPage root = new PanelForPage();
        root.setPageId(pageId);
        root.setName("页面");
        root.setStylesString(ROOT_STYLES);
        root = panelForPageService.save(root);
        root.setCode(root.getId());
        panelForPageService.save(root);

        PanelForPage leaf = new PanelForPage();
        leaf.setPageId(pageId);
        leaf.setParentCode(root.getCode());
        leaf.setName("槽位");
        leaf.setChildrenOrder(0);
        leaf.setStylesString(LEAF_STYLES);
        leaf = panelForPageService.save(leaf);
        leaf.setCode(leaf.getId());
        panelForPageService.save(leaf);

        PanelForPage virtual = new PanelForPage();
        virtual.setPageId(pageId);
        virtual.setParentCode(root.getCode());
        virtual.setName("后台");
        virtual.setCode(root.getCode() + "_back");
        virtual.setChildrenOrder(0);
        virtual.setStylesString(headStyles);
        JSONObject ext = new JSONObject();
        ext.put("isVirtual", true);
        virtual.setExtensions(ext);
        panelForPageService.save(virtual);
    }

    @PutMapping("/recover")
    @ApiOperation(value = "恢复页面信息")
    public RestResponse<?> recoverPage(@ApiParam(value = "页面id") @RequestParam String pageId) {
        MapsPage page = pageService.find(pageId);
        if (page != null) {
            String appId = page.getAppId();
            page.setIsRemoved(false);
            pageService.save(page);
            pageService.updatePageRoute(appId, pageId);
            //修改了page后App的新版本状态改为true
            App app = appService.find(page.getAppId());
            setAppIsNewVersionisTrue(app);
        } else {
            return RestResponse.bad(-40002, "未查找到指定地图");
        }
        return RestResponse.good(page);
    }

    @DeleteMapping("")
    @ApiOperation(value = "删除页面")
    public RestResponse<?> deletePage(@ApiParam(value = "页面id") @RequestParam String pageId) {
        MapsPage page = pageService.find(pageId);
        String appId = page.getAppId();
        App app = appService.find(appId);
        //如果app选择的主页面是当前删除页面需要把app中的清空
        if (Objects.nonNull(app.getHomeUrl()) && Objects.equals(app.getHomeUrl(), pageId)) {
            app.setHomeUrl(null);
            appService.save(app);
        }
//        List<PanelForPage> panelForPageList = appService.findAllPanelByPageId(page.getId());//删除page下的panel
//        if (panelForPageList.size() > 0) {
//            for (PanelForPage panelForPage : panelForPageList) {
//                List<PanelWidgetRelation> panelWidgetRelationList = appService.findAllWidgetByPanelId(panelForPage.getId());//查询panel下的widget
//                if (panelWidgetRelationList.size() > 0) {
//                    for (PanelWidgetRelation panelWidgetRelation : panelWidgetRelationList) {
//                        panelWidgetRelationService.delete(panelWidgetRelation);
//                    }
//                }
//                panelForPageService.delete(panelForPage);
//            }
//        }
//        List<PageRoute> pageRouteList = pageService.queryByappIdandpageId(appId, pageId);
//        //删除app和page之间的关系
//        if (pageRouteList.size() > 0) {
//            for (PageRoute pageRoute : pageRouteList) {
//                pageService.deletePageRoute(pageRoute);
//            }
//        }
        //修改了page后App的新版本状态改为true
        setAppIsNewVersionisTrue(app);
        pageService.delete(page);
        return RestResponse.good("ok");
    }
}
