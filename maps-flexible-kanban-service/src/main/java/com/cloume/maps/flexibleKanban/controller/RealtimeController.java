package com.cloume.maps.flexibleKanban.controller;

import com.alibaba.fastjson.JSON;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.realtime.BrokerClient;
import com.cloume.maps.flexibleKanban.workflow.WorkflowFeed;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/realtime")
public class RealtimeController {

    @Resource
    private WorkflowFeed feed;

    @Resource
    private BrokerClient brokerClient;


    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(HttpServletResponse response) throws IOException {
        if (!loggedIn()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return null;
        }
        SseEmitter emitter = feed.open();
        Map<String, Object> status = new HashMap<String, Object>();
        status.put("type", "status");
        status.put("broker", brokerClient.isReady() ? "up" : "down");
        emitter.send(SseEmitter.event().name("status").data(JSON.toJSONString(status)));
        return emitter;
    }


    private boolean loggedIn() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        Object principal = auth.getPrincipal();
        return principal != null && !"anonymousUser".equals(String.valueOf(principal));
    }
}
