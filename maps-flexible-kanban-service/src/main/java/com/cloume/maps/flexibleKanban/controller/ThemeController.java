package com.cloume.maps.flexibleKanban.controller;

import com.alibaba.fastjson.JSON;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.Theme;
import com.cloume.maps.flexibleKanban.service.IThemeService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/theme")
@Api(tags = "theme")
public class ThemeController {

    @Autowired
    private IThemeService themeService;

    @GetMapping("")
    @ApiOperation(value = "获取配色主题")
    public RestResponse<?> getTheme(@RequestParam(defaultValue = "") String name,
                                    @RequestParam(defaultValue = "false") Boolean isRemoved) {
        List<Theme> themes = themeService.findAllThemes(name, isRemoved);
        for (Theme theme : themes) {
            theme.setGlobal(JSON.parseObject(theme.getGlobalString()));
        }
        return RestResponse.result(0, "success", themes);
    }

    @PostMapping("")
    @ApiOperation(value = "新增配色主题")
    public RestResponse<?> createdTheme(@RequestBody Theme body) {
        if (null == body) {
            log.warn("参数为空 body：{}", body);
            return RestResponse.bad(-401, "参数为空", null);
        }
        Theme theme = themeService.save(body);
        return RestResponse.result(0, "success", theme);
    }

    @PutMapping("")
    @ApiOperation(value = "修改配色主题")
    public RestResponse<?> updateTheme(@RequestBody Theme body) {
        if (body.getId().isEmpty()) {
            log.warn("参数为空 body={}", body);
            return RestResponse.bad(-401, "参数为空", null);
        }
        body.setGlobalString(body.getGlobal().toJSONString());
        return themeService.editTheme(body);
    }

    @DeleteMapping("")
    @ApiOperation(value = "删除配色主题")
    public RestResponse<?> deleteTheme(@RequestParam String id) {
        if (id.isEmpty()) {
            log.warn("无效参数 id={}", id);
            return RestResponse.bad(-402, "无效参数", null);
        }
        return themeService.deleteTheme(id);
    }
}
