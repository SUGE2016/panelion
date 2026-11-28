package com.cloume.maps.flexibleKanban.controller;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.PanelForPage;
import com.cloume.maps.flexibleKanban.service.IPanelForPageService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/17-14:01
 */
@RestController
@Log4j2
@RequestMapping(value = "/panelsForPage")
@Api(tags = "页面分区接口")
public class PanelForPageController {

    @Autowired
    private IPanelForPageService panelForPageService;


    @PostMapping("/{panel-id}")
    @ApiOperation(value = "保存panel")
    public RestResponse<?> updatePanel(@ApiParam("分区id") @PathVariable(name = "panel-id") String panelId,
                                       @ApiParam("分区参数") @RequestBody PanelForPage body) {
        try {
            PanelForPage panel = panelForPageService.find(panelId);
            if (panel == null) {
                return RestResponse.bad(-1, "分区不存在");
            }
            body.setComponentIds(panel.getComponentIds());
            body.setStylesString(body.getStyles().toJSONString());
            panel = (PanelForPage) panel.update(body);
            panel.updateNameWithCode();
            panelForPageService.save(panel);
            return RestResponse.good(panel);
        } catch (Exception e) {
            e.printStackTrace();
            log.error(e.getMessage());
            return RestResponse.bad(-40001, "创建失败");
        }
    }

    @PostMapping("/{panel-id}/split")
    @ApiOperation(value = "切分槽位")
    public RestResponse<?> splitPanel(@ApiParam("分区id") @PathVariable(name = "panel-id") String panelId,
                                      @ApiParam("axis=row|column") @RequestBody(required = false) JSONObject body) {
        try {
            String axis = body == null ? "row" : body.getString("axis");
            String side = body == null ? null : body.getString("side");
            return RestResponse.good(panelForPageService.split(panelId, axis, side));
        } catch (IllegalArgumentException e) {
            return RestResponse.bad(-1, e.getMessage());
        }
    }

    @PostMapping("/{panel-id}/merge")
    @ApiOperation(value = "合并槽位")
    public RestResponse<?> mergePanel(@ApiParam("分区id") @PathVariable(name = "panel-id") String panelId,
                                     @RequestBody(required = false) JSONObject body) {
        try {
            String otherId = body == null ? null : body.getString("otherId");
            return RestResponse.good(panelForPageService.merge(panelId, otherId));
        } catch (IllegalArgumentException e) {
            return RestResponse.bad(-1, e.getMessage());
        }
    }

    @PostMapping("/{panel-id}/insert")
    @ApiOperation(value = "在相邻槽位之间插入空槽")
    public RestResponse<?> insertPanel(@ApiParam("分区id") @PathVariable(name = "panel-id") String panelId,
                                      @RequestBody(required = false) JSONObject body) {
        try {
            String side = body == null ? null : body.getString("side");
            return RestResponse.good(panelForPageService.insertAfter(panelId, side));
        } catch (IllegalArgumentException e) {
            return RestResponse.bad(-1, e.getMessage());
        }
    }

    @PostMapping("/{panel-id}/remove")
    @ApiOperation(value = "删除槽位")
    public RestResponse<?> removePanel(@ApiParam("分区id") @PathVariable(name = "panel-id") String panelId) {
        try {
            return RestResponse.good(panelForPageService.removeSlot(panelId));
        } catch (IllegalArgumentException e) {
            return RestResponse.bad(-1, e.getMessage());
        }
    }

}
