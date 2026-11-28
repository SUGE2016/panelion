package com.cloume.maps.flexibleKanban.controller;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.model.WorkflowRecord;
import com.cloume.maps.flexibleKanban.workflow.WorkflowFeed;
import com.cloume.maps.flexibleKanban.workflow.WorkflowProvider;
import com.cloume.maps.flexibleKanban.workflow.WorkflowResultPublisher;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/workflow")
@Api(tags = "workflow")
public class WorkflowController {

    private static final Logger log = LoggerFactory.getLogger(WorkflowController.class);

    @Autowired
    private WorkflowResultPublisher resultPublisher;

    @Autowired
    private WorkflowFeed feed;

    @Autowired
    private WorkflowProvider workflowProvider;

    @GetMapping("")
    @ApiOperation(value = "流程目录")
    public RestResponse<?> list() {
        return RestResponse.good(workflowProvider.listDefinitions());
    }

    @GetMapping("/{definitionId}")
    @ApiOperation(value = "流程版本")
    public RestResponse<?> listVersions(@PathVariable String definitionId) {
        return RestResponse.good(workflowProvider.listVersions(definitionId));
    }

    @PostMapping("/callback")
    @ApiOperation(value = "执行器回推结果")
    public RestResponse<?> callback(@RequestBody JSONObject body) {
        if (body == null || body.getString("eventName") == null || body.getString("eventName").isEmpty()) {
            return RestResponse.bad(-1, "缺少 eventName");
        }
        try {
            WorkflowRecord saved = resultPublisher.publish(body);
            return RestResponse.good(saved.getSeq());
        } catch (RuntimeException ex) {
            log.warn("workflow record failed", ex);
            return RestResponse.bad(-1, "落账失败");
        }
    }

    @GetMapping("/records")
    @ApiOperation(value = "回调历史")
    public RestResponse<?> records(@RequestParam(value = "after", defaultValue = "0") long after,
                                   @RequestParam(value = "limit", defaultValue = "100") int limit) {
        int size = Math.min(Math.max(limit, 1), 500);
        return RestResponse.good(feed.ledger().list(after, size));
    }

    @GetMapping("/records/latest")
    @ApiOperation(value = "每个事件名的最新一条")
    public RestResponse<?> latest() {
        return RestResponse.good(feed.ledger().latest());
    }
}
