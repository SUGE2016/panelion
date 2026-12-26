package com.cloume.maps.flexibleKanban.controller;

import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.config.KanbanCreatorProperties;
import com.cloume.maps.flexibleKanban.config.KanbanManagerProperties;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * UI probe. No secrets. Whether Creator / Manager are mounted beside Viewer.
 */
@RestController
@RequestMapping("/nav")
public class NavController {

    @Resource
    private KanbanCreatorProperties creatorProperties;

    @Resource
    private KanbanManagerProperties managerProperties;

    @Resource
    private AppAccess access;

    @GetMapping
    public RestResponse<?> mode() {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("manageEmbeds", access.admin());
        body.put("controlled", access.controlled());
        body.put("creator", plugin(creatorProperties.getBase()));
        body.put("manager", plugin(managerProperties.getBase()));
        return RestResponse.good(body);
    }

    private Map<String, Object> plugin(String raw) {
        String base = raw == null ? "" : raw.trim();
        if (StringUtils.hasText(base) && !base.endsWith("/")) {
            base = base + "/";
        }
        boolean on = StringUtils.hasText(base);
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("enabled", on);
        item.put("base", on ? base : "");
        return item;
    }
}
