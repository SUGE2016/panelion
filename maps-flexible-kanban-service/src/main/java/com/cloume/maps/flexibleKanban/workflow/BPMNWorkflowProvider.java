package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.dto.Target;
import com.cloume.maps.flexibleKanban.handler.EventResult;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Component
@ConditionalOnProperty(name = "kanban.workflow.type", havingValue = "bpmn")
public class BPMNWorkflowProvider extends AbstractWorkflowProvider {

    @Value("${kanban.workflow.bpmn.catalog-url:}")
    private String catalogUrl;

    @Value("${kanban.workflow.bpmn.versions-url:}")
    private String versionsUrl;

    @Value("${kanban.workflow.bpmn.start-url:}")
    private String startUrl;

    @Value("${kanban.workflow.bpmn.token:}")
    private String token;

    public BPMNWorkflowProvider(RestTemplate restTemplate) {
        super(restTemplate);
    }

    @Override
    public List<JSONObject> listHandlers() {
        List<JSONObject> out = new ArrayList<JSONObject>();
        for (JSONObject item : listModels()) {
            String name = firstNonEmpty(item.getString("bpmnResourceId"), item.getString("id"), item.getString("name"));
            if (name == null) {
                continue;
            }
            JSONObject handler = new JSONObject();
            handler.put("name", name);
            handler.put("title", firstNonEmpty(item.getString("name"), item.getString("label"), name));
            copyPorts(item, handler);
            copyPorts(portsFromInfo(item.getString("info")), handler);
            JSONObject meta = item.getJSONObject("meta");
            if (meta != null) {
                copyPorts(meta, handler);
            }
            out.add(handler);
        }
        return out;
    }

    @Override
    public Object listDefinitions() {
        return listModels();
    }

    @Override
    public Object listVersions(String definitionId) {
        if (definitionId == null || definitionId.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String url = resolveVersionsUrl(definitionId.trim());
        if (url == null) {
            return Collections.emptyList();
        }
        return objectsOf(rowsOf(getJson(url, token), "result"));
    }

    @Override
    public int start(String handler, EventVo event, JSONObject args) {
        if (!postJson(startUrl, token, startBody(handler, event, args))) {
            log.warn("kanban.workflow.bpmn.start-url empty, skip bpmn start");
            return EventResult.EXECUTE_FAILED;
        }
        log.info("workflow bpmn start handler={}", handler);
        return 0;
    }

    private List<JSONObject> listModels() {
        return objectsOf(rowsOf(getJson(catalogUrl, token), "result"));
    }

    private String resolveVersionsUrl(String definitionId) {
        String prefix = trimToNull(versionsUrl);
        if (prefix == null) {
            return null;
        }
        if (prefix.contains("{id}")) {
            return prefix.replace("{id}", definitionId);
        }
        return prefix + definitionId;
    }

    private JSONObject startBody(String handler, EventVo event, JSONObject args) {
        JSONObject payload = new JSONObject();
        payload.put("flow", handler);
        String version = args == null ? null : args.getString("version");
        if (version != null && !version.isEmpty()) {
            payload.put("version", version);
        }
        JSONObject data = new JSONObject();
        if (event != null) {
            data.put("timestamp", event.getTimestamp());
            data.put("instanceId", event.getInstanceId());
            data.put("eventName", event.getEventName());
            Target target = event.getTarget();
            if (target != null) {
                data.put("appId", target.getAppId());
                data.put("widgetId", target.getWidgetId());
                data.put("pageId", target.getPageId());
            }
            JSONObject tokenWrap = new JSONObject();
            tokenWrap.put("token", event.getToken());
            data.put("data", tokenWrap);
        }
        payload.put("data", data);
        return payload;
    }
}
