package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.List;

@Component
@ConditionalOnProperty(name = "kanban.workflow.type", havingValue = "nodered")
public class NodeRedWorkflowProvider extends AbstractWorkflowProvider {

    @Value("${kanban.workflow.nodered.base-url:}")
    private String baseUrl;

    @Value("${kanban.workflow.nodered.token:}")
    private String token;

    @Value("${kanban.workflow.nodered.start-url:}")
    private String startUrl;

    public NodeRedWorkflowProvider(RestTemplate restTemplate) {
        super(restTemplate);
    }

    @Override
    public List<JSONObject> listHandlers() {
        List<JSONObject> out = new ArrayList<JSONObject>();
        for (JSONObject tab : listTabs()) {
            JSONObject handler = new JSONObject();
            handler.put("name", tab.getString("id"));
            String title = tab.getString("label");
            handler.put("title", title == null || title.isEmpty() ? tab.getString("id") : title);
            copyPorts(tab, handler);
            copyPorts(portsFromInfo(tab.getString("info")), handler);
            copyPorts(portsFromEnv(tab.getJSONArray("env")), handler);
            out.add(handler);
        }
        return out;
    }

    @Override
    public int start(String handler, EventVo event, JSONObject args) {
        if (!postJson(startUrl, token, WorkflowStart.body(handler, event, args))) {
            log.warn("kanban.workflow.nodered.start-url empty, skip nodered start");
            return 0;
        }
        log.info("workflow nodered start handler={}", handler);
        return 0;
    }

    private List<JSONObject> listTabs() {
        if (trimToNull(baseUrl) == null) {
            return new ArrayList<JSONObject>();
        }
        List<JSONObject> tabs = new ArrayList<JSONObject>();
        for (JSONObject node : objectsOf(rowsOf(getJson(trimSlash(baseUrl) + "/flows", token), "flows"))) {
            if (!"tab".equals(node.getString("type"))) {
                continue;
            }
            if (Boolean.TRUE.equals(node.getBoolean("disabled"))) {
                continue;
            }
            if (node.getString("id") == null || node.getString("id").isEmpty()) {
                continue;
            }
            tabs.add(node);
        }
        return tabs;
    }
}
