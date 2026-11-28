package com.cloume.maps.flexibleKanban.controller;

import com.cloume.maps.flexibleKanban.response.RestResponse;
import io.swagger.annotations.ApiOperation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


@RestController
@RequestMapping("/config")
public class ConfigController {

    @GetMapping("/mq")
    @ApiOperation(value = "removed: browser must use /realtime/stream")
    public RestResponse<?> getRabbitMq() {
        return RestResponse.bad(-410, "use GET /realtime/stream with Authorization; broker credentials are not sent to browsers");
    }
}
