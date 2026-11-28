package com.cloume.maps.flexibleKanban.service.Impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.config.S3Config;
import com.cloume.maps.flexibleKanban.dao.WidgetGroupRepository;
import com.cloume.maps.flexibleKanban.dao.WidgetRepository;
import com.cloume.maps.flexibleKanban.model.Widget;
import com.cloume.maps.flexibleKanban.model.WidgetGroup;
import com.cloume.maps.flexibleKanban.service.IWidgetGroupService;
import com.cloume.maps.flexibleKanban.service.IWidgetService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Service
public class WidgetZipImportService {

    private static final String FORMAT = "flexible-kanban-custom-element-v1";

    @Autowired
    private S3Config s3;

    @Autowired
    private IWidgetService widgetService;

    @Autowired
    private IWidgetGroupService widgetGroupService;

    @Autowired
    private WidgetGroupRepository widgetGroupRepository;

    @Autowired
    private WidgetRepository widgetRepository;

    public JSONObject importFromSrc(String src, String groupName) throws Exception {
        if (src == null || src.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少 zip 对象地址");
        }
        if (groupName == null || groupName.trim().isEmpty()) {
            throw new IllegalArgumentException("请选择组别");
        }
        String objectKey = objectKeyFromSrc(src);
        InputStream stored = s3.getFileInputStream(objectKey);
        Map<String, byte[]> files;
        try {
            files = readZip(stored);
        } finally {
            stored.close();
        }

        String manifestPath = findManifest(files);
        if (manifestPath == null) {
            throw new IllegalArgumentException("zip 里没有 manifest.json");
        }
        String prefix = manifestPath.contains("/")
                ? manifestPath.substring(0, manifestPath.lastIndexOf('/') + 1)
                : "";
        JSONObject manifest = JSON.parseObject(new String(files.get(manifestPath), "UTF-8"));
        if (manifest == null || !FORMAT.equals(manifest.getString("format"))) {
            throw new IllegalArgumentException("manifest 不是元件包");
        }
        JSONArray items = manifest.getJSONArray("widgets");
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("manifest.widgets 为空");
        }

        List<String> names = new ArrayList<String>();
        List<String> updated = new ArrayList<String>();
        List<Widget> existing = widgetRepository.findAllByIsRemovedFalse();
        for (int i = 0; i < items.size(); i++) {
            JSONObject item = items.getJSONObject(i);
            String name = item.getString("name");
            String file = item.getString("file");
            if (name == null || file == null || !file.endsWith(".js")) {
                throw new IllegalArgumentException("manifest 条目缺少 name/file");
            }
            byte[] js = files.get(prefix + file);
            if (js == null) {
                throw new IllegalArgumentException("缺少 " + file);
            }
            String jsObject = "script/" + UUID.randomUUID() + "-" + file;
            s3.putBytes(jsObject, js);
            // 同 tag（兜底同名）已存在 → 原地升版，保住 id，页面上的关系不用重建
            Widget widget = findExisting(existing, item.getString("tag"), name);
            boolean inPlace = widget != null;
            if (!inPlace) {
                widget = new Widget();
                String groupId = resolveGroupId(item.getString("group"), groupName);
                widget.setGroupName(groupId);
                widget.setGroupId(groupId);
            }
            widget.setName(name);
            widget.setWidgetName(name);
            widget.setVersion(item.getString("version") != null ? item.getString("version") : "v1.0.0");
            widget.setComment(item.getString("description") != null ? item.getString("description") : name);
            String image = storeIcon(files, prefix, item.getString("icon"), js, name);
            if (!inPlace || !image.isEmpty()) {
                widget.setImage(image);
            }
            widget.setSrc("/file/script?fileName=" + jsObject);
            widget.setFileSize((js.length / 1024) + "KB");
            JSONObject catalog = new JSONObject();
            catalog.put("emits", item.getJSONArray("emits") != null ? item.getJSONArray("emits") : new JSONArray());
            catalog.put("listens", item.getJSONArray("listens") != null ? item.getJSONArray("listens") : new JSONArray());
            widget.setEventsString(catalog.toJSONString());
            JSONObject meta = new JSONObject();
            meta.put("format", "custom-element");
            if (item.getString("runtime") != null) {
                meta.put("runtime", item.getString("runtime"));
            }
            if (item.getString("tag") != null) {
                meta.put("tag", item.getString("tag"));
            }
            widget.setMetaString(meta.toJSONString());
            widgetService.save(widget);
            names.add(name);
            if (inPlace) {
                updated.add(name);
            }
        }

        JSONObject result = new JSONObject();
        result.put("count", names.size());
        result.put("names", names);
        result.put("updated", updated);
        result.put("zipSrc", src);
        return result;
    }

    private static Widget findExisting(List<Widget> existing, String tag, String name) {
        String wantedTag = tag != null ? tag.trim() : "";
        Widget byName = null;
        for (Widget w : existing) {
            if (!wantedTag.isEmpty()) {
                JSONObject meta = null;
                try {
                    meta = JSON.parseObject(w.getMetaString());
                } catch (Exception ignore) {
                    // 旧数据 metaString 可能不是 JSON
                }
                if (meta != null && wantedTag.equals(meta.getString("tag"))) {
                    return w;
                }
            }
            if (byName == null && name != null && name.equals(w.getName())) {
                byName = w;
            }
        }
        return byName;
    }

    private String resolveGroupId(String group, String fallback) {
        String wanted = group != null ? group.trim() : "";
        if (wanted.isEmpty()) {
            return fallback;
        }
        List<WidgetGroup> found = widgetGroupRepository.findByNameAndIsRemoved(wanted, false);
        if (!found.isEmpty()) {
            return found.get(0).getId();
        }
        WidgetGroup created = new WidgetGroup();
        created.setName(wanted);
        created.setComment(wanted);
        widgetGroupService.save(created);
        return created.getId();
    }

    private static String objectKeyFromSrc(String src) {
        int at = src.indexOf("fileName=");
        if (at < 0) {
            throw new IllegalArgumentException("zip 地址无效");
        }
        return src.substring(at + "fileName=".length());
    }

    private static Map<String, byte[]> readZip(InputStream in) throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<String, byte[]>();
        ZipInputStream zis = new ZipInputStream(in);
        ZipEntry entry;
        byte[] buf = new byte[8192];
        while ((entry = zis.getNextEntry()) != null) {
            if (entry.isDirectory()) {
                continue;
            }
            String name = entry.getName().replace('\\', '/');
            if (name.startsWith("/") || name.contains("..")) {
                throw new IllegalArgumentException("非法 zip 路径：" + name);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int n;
            while ((n = zis.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            files.put(name, out.toByteArray());
        }
        return files;
    }

    private String storeIcon(Map<String, byte[]> files, String prefix, String iconName, byte[] js, String widgetName) throws Exception {
        byte[] icon = null;
        String fileName = widgetName + ".png";
        if (iconName != null && !iconName.isEmpty()) {
            icon = files.get(prefix + iconName);
            if (icon != null) {
                fileName = new java.io.File(iconName).getName();
            }
        }
        if (icon == null) {
            icon = decodeIconFromJs(js);
        }
        if (icon == null || icon.length == 0) {
            return "";
        }
        String object = "image/" + UUID.randomUUID() + "-" + fileName;
        s3.putBytes(object, icon);
        return "/file/image?fileName=" + object;
    }

    private static byte[] decodeIconFromJs(byte[] js) {
        String source = new String(js, StandardCharsets.UTF_8);
        int install = source.indexOf(",install:");
        if (install < 0) {
            return null;
        }
        String head = source.substring(0, install);
        int key = head.indexOf("\"icon\":\"");
        if (key < 0) {
            return null;
        }
        int start = key + 8;
        int end = head.indexOf('"', start);
        if (end < 0) {
            return null;
        }
        String uri = head.substring(start, end);
        int comma = uri.indexOf("base64,");
        if (!uri.startsWith("data:image/") || comma < 0) {
            return null;
        }
        return Base64.getDecoder().decode(uri.substring(comma + 7));
    }

    private static String findManifest(Map<String, byte[]> files) {
        if (files.containsKey("manifest.json")) {
            return "manifest.json";
        }
        for (String name : files.keySet()) {
            int slash = name.indexOf('/');
            if (slash > 0 && name.substring(slash + 1).equals("manifest.json") && name.indexOf('/', slash + 1) < 0) {
                return name;
            }
        }
        return null;
    }
}
