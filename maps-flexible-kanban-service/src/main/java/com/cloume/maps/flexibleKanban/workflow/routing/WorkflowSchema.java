package com.cloume.maps.flexibleKanban.workflow.routing;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

import java.math.BigDecimal;
import java.util.*;

/** Bounded JSON Schema profile; unsupported keywords fail closed. No reference resolution. */
public final class WorkflowSchema {
    private WorkflowSchema() {}

    private static final Set<String> KEYS =
            Set.of(
                    "type",
                    "title",
                    "description",
                    "properties",
                    "required",
                    "additionalProperties",
                    "items",
                    "enum",
                    "minimum",
                    "maximum",
                    "minLength",
                    "maxLength",
                    "minItems",
                    "maxItems");

    public static void contract(JSONObject config) {
        if (config == null) return;
        delivery(config);
        if (config.containsKey("workflowRevision")
                && (!(config.get("workflowRevision") instanceof String pin)
                        || !pin.matches("sha256:[0-9a-f]{64}"))) bad();
        if (config.containsKey("inputSchema")) schema(config.get("inputSchema"));
        if (config.containsKey("outputSchemas")) {
            if (!(config.get("outputSchemas") instanceof JSONObject)) bad();
            JSONObject outputs = config.getJSONObject("outputSchemas");
            JSONObject targets = config.getJSONObject("outputs");
            if (targets == null || !targets.keySet().equals(outputs.keySet())) bad();
            for (Object value : outputs.values()) schema(value);
        }
    }

    /**
     * Broadcast keys are page IDs in this App. Each value maps output names to widget instances.
     */
    public static String delivery(JSONObject config) {
        if (config == null) return "reply";
        String mode = config.getString("delivery");
        if (!config.containsKey("delivery")) mode = "reply";
        if (!"reply".equals(mode) && !"page".equals(mode) && !"broadcast".equals(mode)) bad();
        if (!"reply".equals(mode)
                && (!(config.get("outputs") instanceof JSONObject outputs)
                        || outputs.isEmpty()
                        || outputs.size() > 64)) bad();
        if ("broadcast".equals(mode)) {
            if (!(config.get("broadcastTargets") instanceof JSONObject)) bad();
            var pages = config.getJSONObject("broadcastTargets");
            if (pages.isEmpty() || pages.size() > 16) bad();
            for (String page : pages.keySet()) {
                if (page.isBlank()
                        || page.length() > 128
                        || !(pages.get(page) instanceof JSONObject targets)
                        || !targets.keySet().equals(config.getJSONObject("outputs").keySet())
                        || targets.values().stream()
                                .anyMatch(
                                        v ->
                                                !(v instanceof String id)
                                                        || id.isBlank()
                                                        || id.length() > 128)) bad();
            }
        } else if (config.containsKey("broadcastTargets")) bad();
        return mode;
    }

    public static void schema(Object value) {
        if (JSON.toJSONString(value).getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                > 16384) bad();
        definition(value, 0);
        if (!"object".equals(((JSONObject) value).getString("type"))) bad();
    }

    private static void definition(Object value, int depth) {
        if (!(value instanceof JSONObject) || depth > 12) bad();
        JSONObject s = (JSONObject) value;
        if (!KEYS.containsAll(s.keySet()) || !(s.get("type") instanceof String)) bad();
        String type = s.getString("type");
        if (!Set.of("object", "array", "string", "number", "integer", "boolean", "null")
                .contains(type)) bad();
        for (String annotation : List.of("title", "description"))
            if (s.containsKey(annotation) && !(s.get(annotation) instanceof String)) bad();
        for (String key :
                List.of("minimum", "maximum", "minLength", "maxLength", "minItems", "maxItems")) {
            if (!s.containsKey(key)) continue;
            if (!(s.get(key) instanceof Number)) bad();
            BigDecimal n = new BigDecimal(s.get(key).toString());
            if (!key.equals("minimum")
                    && !key.equals("maximum")
                    && (n.signum() < 0
                            || n.stripTrailingZeros().scale() > 0
                            || n.compareTo(BigDecimal.valueOf(65536)) > 0)) bad();
            if ((key.endsWith("Length") && !type.equals("string"))
                    || (key.endsWith("Items") && !type.equals("array"))
                    || ((key.equals("minimum") || key.equals("maximum"))
                            && !Set.of("number", "integer").contains(type))) bad();
        }
        for (String[] pair :
                List.of(
                        new String[] {"minimum", "maximum"},
                        new String[] {"minLength", "maxLength"},
                        new String[] {"minItems", "maxItems"}))
            if (s.containsKey(pair[0])
                    && s.containsKey(pair[1])
                    && s.getBigDecimal(pair[0]).compareTo(s.getBigDecimal(pair[1])) > 0) bad();
        if (s.containsKey("enum")
                && (!(s.get("enum") instanceof List<?> values)
                        || values.isEmpty()
                        || values.size() > 100)) bad();
        if (s.containsKey("properties")) {
            if (!type.equals("object") || !(s.get("properties") instanceof JSONObject)) bad();
            for (Object child : s.getJSONObject("properties").values())
                definition(child, depth + 1);
        }
        if (s.containsKey("required")) {
            if (!type.equals("object") || !(s.get("required") instanceof List<?>)) bad();
            for (Object key : (List<?>) s.get("required")) if (!(key instanceof String)) bad();
        }
        if (s.containsKey("additionalProperties")
                && (!type.equals("object") || !(s.get("additionalProperties") instanceof Boolean)))
            bad();
        if (s.containsKey("items")) {
            if (!type.equals("array")) bad();
            definition(s.get("items"), depth + 1);
        }
    }

    public static boolean accepts(Object schema, Object value) {
        if (schema == null) return value instanceof Map<?, ?>;
        schema(schema);
        return matches((JSONObject) schema, value);
    }

    private static boolean matches(JSONObject s, Object value) {
        String type = s.getString("type");
        boolean valid =
                switch (type) {
                    case "object" -> value instanceof Map<?, ?>;
                    case "array" -> value instanceof List<?>;
                    case "string" -> value instanceof String;
                    case "number" -> value instanceof Number;
                    case "integer" ->
                            value instanceof Number
                                    && new BigDecimal(value.toString()).stripTrailingZeros().scale()
                                            <= 0;
                    case "boolean" -> value instanceof Boolean;
                    case "null" -> value == null;
                    default -> false;
                };
        if (!valid) return false;
        if (s.containsKey("enum")
                && ((List<?>) s.get("enum")).stream().noneMatch(v -> equal(v, value))) return false;
        if (value instanceof Map<?, ?> object) {
            JSONObject props = s.getJSONObject("properties");
            if (s.containsKey("required"))
                for (Object key : (List<?>) s.get("required"))
                    if (!object.containsKey(key)) return false;
            for (var entry : object.entrySet()) {
                Object child = props == null ? null : props.get(entry.getKey());
                if (child == null && Boolean.FALSE.equals(s.get("additionalProperties")))
                    return false;
                if (child != null && !matches((JSONObject) child, entry.getValue())) return false;
            }
        }
        if (value instanceof List<?> list) {
            if (!range(s, BigDecimal.valueOf(list.size()), "minItems", "maxItems")) return false;
            if (s.containsKey("items"))
                for (Object item : list) if (!matches(s.getJSONObject("items"), item)) return false;
        }
        if (value instanceof String text
                && !range(
                        s,
                        BigDecimal.valueOf(text.codePointCount(0, text.length())),
                        "minLength",
                        "maxLength")) return false;
        return !(value instanceof Number)
                || range(s, new BigDecimal(value.toString()), "minimum", "maximum");
    }

    private static boolean equal(Object one, Object two) {
        if (one instanceof Number && two instanceof Number)
            return new BigDecimal(one.toString()).compareTo(new BigDecimal(two.toString())) == 0;
        if (one instanceof Map<?, ?> a && two instanceof Map<?, ?> b)
            return a.keySet().equals(b.keySet())
                    && a.keySet().stream().allMatch(k -> equal(a.get(k), b.get(k)));
        if (one instanceof List<?> a && two instanceof List<?> b) {
            if (a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) if (!equal(a.get(i), b.get(i))) return false;
            return true;
        }
        return Objects.equals(one, two);
    }

    private static boolean range(JSONObject s, BigDecimal n, String min, String max) {
        return (!s.containsKey(min) || n.compareTo(s.getBigDecimal(min)) >= 0)
                && (!s.containsKey(max) || n.compareTo(s.getBigDecimal(max)) <= 0);
    }

    private static void bad() {
        throw new IllegalArgumentException("Invalid or unsupported workflow Schema");
    }
}
