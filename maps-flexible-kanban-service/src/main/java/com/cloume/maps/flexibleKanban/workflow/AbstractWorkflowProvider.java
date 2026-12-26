package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * HTTP 执行器共用 GET/POST 与 JSON 行解析。引擎差异放在派生类。
 */
public abstract class AbstractWorkflowProvider implements WorkflowProvider {

    protected final Logger log = LoggerFactory.getLogger(getClass());
    protected final RestTemplate restTemplate;

    protected AbstractWorkflowProvider(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    @Override
    public Object listDefinitions() {
        return listHandlers();
    }

    @Override
    public Object listVersions(String definitionId) {
        return Collections.emptyList();
    }

    protected Object getJson(String url, String token) {
        if (trimToNull(url) == null) {
            return null;
        }
        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<Void>(authHeaders(token)), String.class);
            return JSON.parse(response.getBody());
        } catch (Exception e) {
            log.warn("workflow get skipped: {}", e.getMessage());
            return null;
        }
    }

    protected boolean postJson(String url, String token, JSONObject body) {
        if (trimToNull(url) == null || body == null) {
            return false;
        }
        HttpHeaders headers = authHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        restTemplate.postForObject(url, new HttpEntity<String>(body.toJSONString(), headers), String.class);
        return true;
    }

    protected static HttpHeaders authHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null && !token.trim().isEmpty()) {
            headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + token.trim());
        }
        return headers;
    }

    protected static JSONArray rowsOf(Object parsed, String key) {
        if (parsed instanceof JSONArray) {
            return (JSONArray) parsed;
        }
        if (parsed instanceof JSONObject) {
            JSONObject obj = (JSONObject) parsed;
            if (key != null && obj.get(key) instanceof JSONArray) {
                return obj.getJSONArray(key);
            }
        }
        return new JSONArray();
    }

    protected static List<JSONObject> objectsOf(JSONArray rows) {
        List<JSONObject> items = new ArrayList<JSONObject>();
        if (rows == null) {
            return items;
        }
        for (int i = 0; i < rows.size(); i++) {
            Object row = rows.get(i);
            if (row instanceof JSONObject) {
                items.add((JSONObject) row);
            }
        }
        return items;
    }

    /**
     * Copy the common catalog ports. Providers map their own metadata into
     * args / inputs / outputs (string or { name }).
     */
    protected static void copyPorts(JSONObject from, JSONObject to) {
        if (from == null || to == null) {
            return;
        }
        for (String key : List.of("handlerId", "namespace", "handlerName")) {
            if (from.containsKey(key)) to.put(key, from.getString(key));
        }
        for (String key : List.of("inputSchema", "outputSchemas")) {
            if (from.containsKey(key)) to.put(key, from.get(key));
        }
        putNames(to, "args", from.get("args"));
        putNames(to, "inputs", from.get("inputs"));
        putNames(to, "outputs", from.get("outputs"));
        JSONObject nested = from.getJSONObject("kanban");
        if (nested != null) {
            copyPorts(nested, to);
        }
    }

    protected static JSONObject portsFromInfo(String info) {
        JSONObject out = new JSONObject();
        if (info == null) {
            return out;
        }
        String trimmed = info.trim();
        JSONObject parsed = tryObject(trimmed);
        if (parsed != null) {
            copyPorts(parsed, out);
            return out;
        }
        String fenced = extractFence(info, "kanban");
        if (fenced == null) {
            fenced = extractFence(info, "json");
        }
        parsed = tryObject(fenced);
        if (parsed != null) {
            copyPorts(parsed, out);
        }
        return out;
    }

    protected static JSONObject portsFromEnv(JSONArray env) {
        JSONObject out = new JSONObject();
        if (env == null) {
            return out;
        }
        for (int i = 0; i < env.size(); i++) {
            Object row = env.get(i);
            if (!(row instanceof JSONObject)) {
                continue;
            }
            JSONObject item = (JSONObject) row;
            String name = item.getString("name");
            if (!"args".equals(name) && !"inputs".equals(name) && !"outputs".equals(name)) {
                continue;
            }
            putNames(out, name, item.get("value"));
        }
        return out;
    }

    private static void putNames(JSONObject to, String key, Object raw) {
        List<String> names = new ArrayList<String>();
        if (raw instanceof String) {
            String text = ((String) raw).trim();
            if (text.startsWith("[")) {
                names.addAll(stringItems(JSON.parse(text)));
            } else if (!text.isEmpty()) {
                for (String part : text.split("[,\\s]+")) {
                    if (!part.isEmpty()) {
                        names.add(part);
                    }
                }
            }
        } else {
            names.addAll(stringItems(raw));
        }
        if (!names.isEmpty()) {
            to.put(key, names);
        }
    }

    private static List<String> stringItems(Object raw) {
        List<String> names = new ArrayList<String>();
        if (!(raw instanceof Iterable)) {
            return names;
        }
        for (Object item : (Iterable<?>) raw) {
            String name = null;
            if (item instanceof String) {
                name = ((String) item).trim();
            } else if (item instanceof JSONObject) {
                name = ((JSONObject) item).getString("name");
            }
            if (name != null && !name.isEmpty() && !names.contains(name)) {
                names.add(name);
            }
        }
        return names;
    }

    private static JSONObject tryObject(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (!trimmed.startsWith("{")) {
            return null;
        }
        try {
            Object parsed = JSON.parse(trimmed);
            return parsed instanceof JSONObject ? (JSONObject) parsed : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String extractFence(String text, String lang) {
        String open = "```" + lang;
        int start = text.indexOf(open);
        if (start < 0) {
            return null;
        }
        int from = start + open.length();
        if (from < text.length() && text.charAt(from) == '\r') {
            from++;
        }
        if (from < text.length() && text.charAt(from) == '\n') {
            from++;
        }
        int end = text.indexOf("```", from);
        if (end < 0) {
            return null;
        }
        return text.substring(from, end);
    }

    protected static String firstNonEmpty(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return null;
    }

    protected static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    protected static String trimSlash(String url) {
        String value = url.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }
}
