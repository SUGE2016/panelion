package com.cloume.maps.flexibleKanban.controller;

import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/handlers")
@Api(tags = "handlers")
public class HandlerController {

    @Autowired
    private HandlerRegistry handlerRegistry;

    @GetMapping("")
    @ApiOperation(value = "处理器注册表（平台 + service + 流程目录）")
    public RestResponse<?> list() {
        return RestResponse.good(handlerRegistry.list());
    }
}
