package com.cloume.maps.flexibleKanban.controller;

import com.cloume.maps.flexibleKanban.model.view.ShellEmbedItemView;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.service.ViewerShellEmbedService;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;

import jakarta.annotation.Resource;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(value = "/settings/shell-embeds")
@Api(tags = {"Viewer 自定义菜单"})
public class ViewerShellEmbedController {
    @Resource private ViewerShellEmbedService shellEmbedService;

    @org.springframework.web.bind.annotation.ExceptionHandler(IllegalArgumentException.class)
    @org.springframework.web.bind.annotation.ResponseStatus(
            org.springframework.http.HttpStatus.BAD_REQUEST)
    public RestResponse<?> invalidMenu() {
        return RestResponse.bad(-40001, "Invalid menu or untrusted origin");
    }

    @GetMapping
    @ApiOperation(value = "查询自定义菜单列表")
    public RestResponse<?> list(
            @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "visibleOnly", required = false) Boolean visibleOnly) {
        return RestResponse.good(shellEmbedService.list(scope, visibleOnly));
    }

    @PostMapping
    @ApiOperation(value = "新增一条自定义菜单")
    public RestResponse<?> create(
            @RequestBody ShellEmbedItemView body,
            @RequestParam(value = "scope", required = false) String scope) {
        return RestResponse.good(shellEmbedService.create(body, scope));
    }

    @PutMapping(value = "/{id}")
    @ApiOperation(value = "修改指定 id 的菜单")
    public RestResponse<?> update(
            @PathVariable(value = "id") String id,
            @RequestBody ShellEmbedItemView body,
            @RequestParam(value = "scope", required = false) String scope) {
        if (body != null) {
            body.setId(id);
        }
        return RestResponse.good(shellEmbedService.update(id, body, scope));
    }

    @DeleteMapping(value = "/{id}")
    @ApiOperation(value = "删除指定 id 的菜单")
    public RestResponse<?> delete(
            @PathVariable(value = "id") String id,
            @RequestParam(value = "scope", required = false) String scope) {
        shellEmbedService.delete(id, scope);
        return RestResponse.good(true);
    }

    @PutMapping
    @ApiOperation(value = "全量覆盖菜单列表（顺序即顶栏排序）")
    public RestResponse<?> replaceAll(
            @RequestBody List<ShellEmbedItemView> items,
            @RequestParam(value = "scope", required = false) String scope) {
        return RestResponse.good(shellEmbedService.replaceAll(items, scope));
    }
}
