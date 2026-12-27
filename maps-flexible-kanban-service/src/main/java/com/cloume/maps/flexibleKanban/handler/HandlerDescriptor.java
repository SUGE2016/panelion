package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.workflow.routing.WorkflowSchema;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class HandlerDescriptor {

    private String id;
    private String namespace;
    private String target;
    private String connectionId;
    private List<String> workflowCapabilities;
    private List<String> aliases;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private JSONObject inputSchema;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private JSONObject outputSchemas;
    private String name;
    private String title;
    private String source;
    private String exec;
    private List<String> args = new ArrayList<String>();
    private List<String> inputs = new ArrayList<String>();
    private List<String> outputs = new ArrayList<String>();

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public List<String> getWorkflowCapabilities() {
        return workflowCapabilities;
    }

    HandlerDescriptor forEngine(String connection, List<String> capabilities) {
        if (id == null) throw new IllegalArgumentException("Named engines require a Handler UUID");
        var copy = new HandlerDescriptor();
        org.springframework.beans.BeanUtils.copyProperties(this, copy);
        copy.target = executionTarget();
        copy.namespace = connection;
        copy.connectionId = connection;
        copy.workflowCapabilities = List.copyOf(capabilities);
        return copy;
    }

    public boolean requiresScopedDispatch() {
        return connectionId != null;
    }

    public static HandlerDescriptor of(String name, String title, String source, String exec, String... args) {
        HandlerDescriptor d = new HandlerDescriptor();
        d.name = name;
        d.title = title;
        d.source = source;
        d.exec = exec;
        if (args != null && args.length > 0) {
            d.args = new ArrayList<String>(Arrays.asList(args));
        }
        return d;
    }

    public static HandlerDescriptor workflow(String name, String title) {
        return of(name, title, "workflow", "workflow");
    }

    public static HandlerDescriptor workflow(JSONObject item) {
        if (item == null) {
            return null;
        }
        String name = item.getString("name");
        if (name == null || name.isEmpty()) {
            return null;
        }
        String title = item.getString("title");
        HandlerDescriptor d = workflow(name, title == null || title.isEmpty() ? name : title);
        d.target = name;
        if (item.getString("handlerName") != null) d.name = item.getString("handlerName");
        d.namespace = item.getString("namespace");
        d.setId(item.getString("handlerId"));
        d.args = namesOf(item.get("args"));
        d.inputs = namesOf(item.get("inputs"));
        d.outputs = namesOf(item.get("outputs"));
        d.inputSchema = schemaObject(item, "inputSchema");
        d.outputSchemas = schemaObject(item, "outputSchemas");
        return d;
    }

    private static JSONObject schemaObject(JSONObject item, String key) {
        if (!item.containsKey(key)) return null;
        if (item.get(key) instanceof JSONObject schema) return schema;
        throw new IllegalArgumentException("Invalid handler " + key);
    }

    void validateContract() {
        if (inputSchema != null) {
            WorkflowSchema.schema(inputSchema);
            JSONObject properties = inputSchema.getJSONObject("properties");
            inputs = properties == null ? List.of() : List.copyOf(properties.keySet());
            if (inputSchema.get("required") instanceof List<?> keys && !inputs.containsAll(keys))
                throw new IllegalArgumentException("Unknown required input");
        }
        if (outputSchemas != null) {
            if (outputSchemas.isEmpty() || outputSchemas.size() > 64 || outputSchemas.keySet().stream().anyMatch(String::isBlank))
                throw new IllegalArgumentException("Invalid handler outputs");
            outputSchemas.values().forEach(WorkflowSchema::schema);
            outputs = List.copyOf(outputSchemas.keySet());
        }
    }

    public boolean hasContract() {
        return requiresScopedDispatch() || inputSchema != null || outputSchemas != null;
    }

    public boolean matchesSnapshot(JSONObject config) {
        if (config == null) return !hasContract();
        return ((!requiresScopedDispatch() && !config.containsKey("handlerContract"))
                || contractIdentity().equals(config.get("handlerContract")))
                && (inputSchema == null || inputSchema.equals(config.get("inputSchema")))
                && (outputSchemas == null || outputSchemas.equals(config.get("outputSchemas")));
    }

    public JSONObject contractIdentity() {
        JSONObject identity = new JSONObject();
        identity.put("id", getId());
        identity.put("input", inputSchema != null);
        identity.put("output", outputSchemas != null);
        if (requiresScopedDispatch()) {
            identity.put("connectionId", connectionId);
            identity.put("target", executionTarget());
        }
        return identity;
    }

    public JSONObject getInputSchema() { return inputSchema; }
    public void setInputSchema(JSONObject schema) { inputSchema = schema; }
    public JSONObject getOutputSchemas() { return outputSchemas; }
    public void setOutputSchemas(JSONObject schemas) { outputSchemas = schemas; }

    static List<String> namesOf(Object raw) {
        List<String> out = new ArrayList<String>();
        if (raw instanceof Iterable) {
            for (Object item : (Iterable<?>) raw) {
                String name = nameOf(item);
                if (name != null && !name.isEmpty() && !out.contains(name)) {
                    out.add(name);
                }
            }
        }
        return out;
    }

    private static String nameOf(Object item) {
        if (item == null) {
            return null;
        }
        if (item instanceof String) {
            return ((String) item).trim();
        }
        if (item instanceof JSONObject) {
            return ((JSONObject) item).getString("name");
        }
        return String.valueOf(item).trim();
    }

    public String getId() {
        if (id != null) return id;
        // Old descriptors have no persistent ID. Keep their identity across restarts and adapters.
        return UUID.nameUUIDFromBytes(("panelion.handler:" + getQualifiedName())
                .getBytes(StandardCharsets.UTF_8)).toString();
    }

    public void setId(String id) {
        this.id = id == null ? null : id.toLowerCase(java.util.Locale.ROOT);
    }

    public String getNamespace() {
        if (namespace != null) return namespace;
        return "platform".equals(source) ? "platform" : "default";
    }

    public void setNamespace(String namespace) {
        this.namespace = namespace;
    }

    public String getQualifiedName() {
        return getNamespace() + "." + name;
    }

    public List<String> getAliases() {
        return aliases;
    }

    void aliases(List<String> aliases) {
        this.aliases = aliases;
    }

    public String executionTarget() {
        return target == null ? name : target;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getExec() {
        return exec;
    }

    public void setExec(String exec) {
        this.exec = exec;
    }

    public List<String> getArgs() {
        return args;
    }

    public void setArgs(List<String> args) {
        this.args = args;
    }

    public List<String> getInputs() {
        return inputs;
    }

    public void setInputs(List<String> inputs) {
        this.inputs = inputs;
    }

    public List<String> getOutputs() {
        return outputs;
    }

    public void setOutputs(List<String> outputs) {
        this.outputs = outputs;
    }
}
