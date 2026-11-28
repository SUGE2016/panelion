package com.cloume.maps.flexibleKanban.handler;

import com.alibaba.fastjson.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class HandlerDescriptor {

    private String name;
    private String title;
    private String source;
    private String exec;
    private List<String> args = new ArrayList<String>();
    private List<String> inputs = new ArrayList<String>();
    private List<String> outputs = new ArrayList<String>();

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
        d.args = namesOf(item.get("args"));
        d.inputs = namesOf(item.get("inputs"));
        d.outputs = namesOf(item.get("outputs"));
        return d;
    }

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
