package com.cloume.maps.flexibleKanban.controller;

import com.cloume.maps.flexibleKanban.response.PagingRestResponse;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.WidgetGroup;
import com.cloume.maps.flexibleKanban.service.IWidgetGroupService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/7/1-10:39
 */
@RestController
@RequestMapping(value = "/widgetGroups")
@Api(tags = "小组件组")
public class WidgetGroupController {

    @Autowired
    private IWidgetGroupService widgetGroupService;

    @GetMapping("")
    @ApiOperation(value = "小组件组列表")
    public PagingRestResponse<?> getList(@RequestParam(defaultValue = "") String name, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size){
        int pageIndex = Math.max(page, 1) - 1;
        Page<WidgetGroup> widgetGroups = widgetGroupService.list(name, pageIndex, size);
        return PagingRestResponse.good(widgetGroups.getContent(), widgetGroups.getTotalElements());
    }

    @PostMapping("")
    @ApiOperation(value = "创建小组件组")
    public RestResponse createWidgetGroup(@ApiParam("小组件组参数") @RequestBody WidgetGroup body){
        try{
            widgetGroupService.save(body);
            return RestResponse.good(body);
        }
        catch (Exception e){
            return RestResponse.bad(-40001, "创建失败");
        }
    }

    @PutMapping("")
    @ApiOperation(value = "修改小组件组信息")
    public RestResponse<?> modifyWidgetGroup(@ApiParam(value = "小组件组id")@RequestParam String groupId, @ApiParam(value = "小组件组参数")@RequestBody WidgetGroup body){
        WidgetGroup widgetGroup = widgetGroupService.find(groupId);
        if(widgetGroup != null){
            widgetGroup = (WidgetGroup) widgetGroup.update(body);
            widgetGroupService.save(widgetGroup);
        }
        else{
            return RestResponse.bad(-40002, "未查找到指定小组件组");
        }
        return RestResponse.good(widgetGroup);
    }

    @DeleteMapping("")
    @ApiOperation(value = "删除小组件组")
    public RestResponse<?> deleteWidgetGroup(@ApiParam(value = "小组件组id") @RequestParam String groupId){
        WidgetGroup widgetGroup = widgetGroupService.find(groupId);
        if(widgetGroup != null){
            widgetGroupService.delete(widgetGroup);
        }
        else {
            return RestResponse.bad(-40002, "未查找到指定小组件组");
        }
        return RestResponse.good("ok");
    }
}
