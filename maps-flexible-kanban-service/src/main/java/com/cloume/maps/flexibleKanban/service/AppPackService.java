package com.cloume.maps.flexibleKanban.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.config.S3Config;
import com.cloume.maps.flexibleKanban.dao.AppClientRepository;
import com.cloume.maps.flexibleKanban.dao.AppRepository;
import com.cloume.maps.flexibleKanban.dao.PageRepository;
import com.cloume.maps.flexibleKanban.dao.PageRouteRepository;
import com.cloume.maps.flexibleKanban.dao.PanelForPageRepository;
import com.cloume.maps.flexibleKanban.dao.PanelWidgetRelationRepository;
import com.cloume.maps.flexibleKanban.dao.ThemeRepository;
import com.cloume.maps.flexibleKanban.dao.WidgetGroupRepository;
import com.cloume.maps.flexibleKanban.dao.WidgetRepository;
import com.cloume.maps.flexibleKanban.model.App;
import com.cloume.maps.flexibleKanban.model.MapsPage;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.PanelForPage;
import com.cloume.maps.flexibleKanban.model.PanelWidgetRelation;
import com.cloume.maps.flexibleKanban.model.Theme;
import com.cloume.maps.flexibleKanban.model.Widget;
import com.cloume.maps.flexibleKanban.model.WidgetGroup;
import com.cloume.maps.flexibleKanban.model.client.AppClient;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.ReplicationMode;
import org.hibernate.Session;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 应用包：页面、槽位树、元件实例、路由、元件定义和引用的文件。
 */
@Service
public class AppPackService {

    public static final String FORMAT = "flexible-kanban-app/1";

    private static final Pattern FILE_NAME = Pattern.compile("fileName=([^&\"'\\s]+)");

    @Autowired
    private AppRepository appRepository;
    @Autowired
    private AppClientRepository appClientRepository;
    @Autowired
    private PageRepository pageRepository;
    @Autowired
    private PanelForPageRepository panelForPageRepository;
    @Autowired
    private PanelWidgetRelationRepository panelWidgetRelationRepository;
    @Autowired
    private PageRouteRepository pageRouteRepository;
    @Autowired
    private WidgetRepository widgetRepository;
    @Autowired
    private WidgetGroupRepository widgetGroupRepository;
    @Autowired
    private ThemeRepository themeRepository;
    @Autowired
    private IAppService appService;
    @Autowired
    private S3Config s3Config;

    @PersistenceContext
    private EntityManager entityManager;

    public String packageFileName(String appId) {
        App app = appRepository.findById(appId).orElse(null);
        String name = app == null || StringUtils.isBlank(app.getName()) ? "app" : app.getName().trim();
        return name.replaceAll("[\\\\/:*?\"<>|]", "_") + ".zip";
    }

    public byte[] buildPackage(String appId) throws Exception {
        App app = appRepository.findById(appId).orElse(null);
        if (app == null || Boolean.TRUE.equals(app.getIsRemoved())) {
            throw new IllegalArgumentException("应用不存在");
        }
        List<MapsPage> pages = new ArrayList<MapsPage>();
        List<PanelForPage> panels = new ArrayList<PanelForPage>();
        List<PanelWidgetRelation> relations = new ArrayList<PanelWidgetRelation>();
        List<PageRoute> routes = new ArrayList<PageRoute>();
        Set<String> widgetIds = new HashSet<String>();
        for (MapsPage page : pageRepository.findAllByAppId(appId)) {
            if (Boolean.TRUE.equals(page.getIsRemoved())) {
                continue;
            }
            pages.add(page);
            for (PanelForPage panel : panelForPageRepository.findAllByPageId(page.getId())) {
                if (Boolean.TRUE.equals(panel.getIsRemoved())) {
                    continue;
                }
                panels.add(panel);
                for (PanelWidgetRelation relation : panelWidgetRelationRepository.findAllByPanelId(panel.getId())) {
                    if (Boolean.TRUE.equals(relation.getIsRemoved())) {
                        continue;
                    }
                    relations.add(relation);
                    if (StringUtils.isNotBlank(relation.getWidgetId())) {
                        widgetIds.add(relation.getWidgetId());
                    }
                }
            }
            for (PageRoute route : pageRouteRepository.findAllByAppIdAndPageId(appId, page.getId())) {
                if (!Boolean.TRUE.equals(route.getIsRemoved())) {
                    routes.add(route);
                }
            }
        }
        List<Widget> widgets = new ArrayList<Widget>();
        Set<String> groupIds = new HashSet<String>();
        for (String widgetId : widgetIds) {
            Widget widget = widgetRepository.findById(widgetId).orElse(null);
            if (widget == null) {
                continue;
            }
            widgets.add(widget);
            if (StringUtils.isNotBlank(widget.getGroupId())) {
                groupIds.add(widget.getGroupId());
            }
        }
        List<WidgetGroup> groups = new ArrayList<WidgetGroup>();
        for (String groupId : groupIds) {
            WidgetGroup group = widgetGroupRepository.findById(groupId).orElse(null);
            if (group != null) {
                groups.add(group);
            }
        }
        List<Theme> themes = new ArrayList<Theme>();
        Set<String> themeIds = themeIds(JSON.toJSONString(app), JSON.toJSONString(pages));
        for (String themeId : themeIds) {
            Theme theme = themeRepository.findById(themeId).orElse(null);
            if (theme != null) {
                themes.add(theme);
            }
        }
        Map<String, String> entries = new LinkedHashMap<String, String>();
        JSONObject manifest = new JSONObject();
        manifest.put("format", FORMAT);
        manifest.put("name", app.getName());
        entries.put("manifest.json", manifest.toJSONString());
        entries.put("app.json", JSON.toJSONString(app));
        entries.put("pages.json", JSON.toJSONString(pages));
        entries.put("panels.json", JSON.toJSONString(panels));
        entries.put("relations.json", JSON.toJSONString(relations));
        entries.put("routes.json", JSON.toJSONString(routes));
        entries.put("widgets.json", JSON.toJSONString(widgets));
        entries.put("groups.json", JSON.toJSONString(groups));
        entries.put("themes.json", JSON.toJSONString(themes));
        Map<String, byte[]> assets = new LinkedHashMap<String, byte[]>();
        StringBuilder joined = new StringBuilder();
        for (String text : entries.values()) {
            joined.append(text);
        }
        for (String key : fileKeys(joined.toString())) {
            try (InputStream in = s3Config.getFileInputStream(key)) {
                assets.put(key, readAll(in));
            } catch (Exception e) {
                throw new IllegalArgumentException("缺少文件 " + key);
            }
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(bos);
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            zip.putNextEntry(new ZipEntry(entry.getKey()));
            zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        for (Map.Entry<String, byte[]> asset : assets.entrySet()) {
            zip.putNextEntry(new ZipEntry("assets/" + asset.getKey()));
            zip.write(asset.getValue());
            zip.closeEntry();
        }
        zip.close();
        return bos.toByteArray();
    }

    @Transactional(rollbackFor = Exception.class)
    public RestResponse<?> importPackage(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            return RestResponse.bad(-400, "请选择应用包");
        }
        Map<String, byte[]> zip;
        try {
            zip = readZip(file.getInputStream());
        } catch (com.cloume.maps.flexibleKanban.utils.BoundedArchive.LimitExceeded ex) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE, ex.getMessage(), ex);
        }
        String manifestText = text(zip, "manifest.json");
        JSONObject manifest = JSON.parseObject(manifestText);
        if (manifest == null || !FORMAT.equals(manifest.getString("format"))) {
            return RestResponse.bad(-400, "不是柔性看板应用包");
        }
        String appText = text(zip, "app.json");
        App packedApp = JSON.parseObject(appText, App.class);
        if (packedApp == null || StringUtils.isBlank(packedApp.getName())) {
            return RestResponse.bad(-400, "应用包缺少名称");
        }
        String name = packedApp.getName().trim();
        for (App existing : appRepository.findAllByIsRemovedFalse()) {
            if (name.equals(existing.getName())) {
                return RestResponse.bad(-400, "已有同名应用");
            }
        }
        String pagesText = text(zip, "pages.json");
        String panelsText = text(zip, "panels.json");
        String relationsText = text(zip, "relations.json");
        String routesText = text(zip, "routes.json");
        String widgetsText = text(zip, "widgets.json");
        String groupsText = text(zip, "groups.json");
        String themesText = text(zip, "themes.json");
        Map<String, String> idMap = new LinkedHashMap<String, String>();
        Set<String> reuse = new HashSet<String>();
        mapGroups(JSON.parseArray(groupsText), idMap, reuse);
        mapWidgets(JSON.parseArray(widgetsText), idMap, reuse);
        mapThemes(JSON.parseArray(themesText), idMap, reuse);
        mapNew(JSON.parseObject(appText), idMap);
        mapNew(JSON.parseArray(pagesText), idMap);
        mapNew(JSON.parseArray(panelsText), idMap);
        mapNew(JSON.parseArray(relationsText), idMap);
        mapNew(JSON.parseArray(routesText), idMap);
        appText = rewrite(appText, idMap);
        pagesText = rewrite(pagesText, idMap);
        panelsText = rewrite(panelsText, idMap);
        relationsText = rewrite(relationsText, idMap);
        routesText = rewrite(routesText, idMap);
        widgetsText = rewrite(widgetsText, idMap);
        groupsText = rewrite(groupsText, idMap);
        themesText = rewrite(themesText, idMap);
        StringBuilder joined = new StringBuilder();
        joined.append(appText).append(pagesText).append(panelsText).append(relationsText);
        joined.append(routesText).append(widgetsText).append(groupsText).append(themesText);
        for (String key : fileKeys(joined.toString())) {
            byte[] bytes = zip.get("assets/" + key);
            if (bytes == null) {
                throw new IllegalArgumentException("应用包缺少文件 " + key);
            }
            s3Config.putBytes(key, bytes);
        }
        for (WidgetGroup group : JSON.parseArray(groupsText, WidgetGroup.class)) {
            if (!reuse.contains(group.getId())) {
                insertRow(group);
            }
        }
        for (Theme theme : JSON.parseArray(themesText, Theme.class)) {
            if (!reuse.contains(theme.getId())) {
                insertRow(theme);
            }
        }
        for (Widget widget : JSON.parseArray(widgetsText, Widget.class)) {
            if (!reuse.contains(widget.getId())) {
                insertRow(widget);
            }
        }
        App app = JSON.parseObject(appText, App.class);
        app.setName(name);
        app.setIsRelease(false);
        app.setIsNewVersion(false);
        insertRow(app);
        insertRows(JSON.parseArray(pagesText, MapsPage.class));
        insertRows(JSON.parseArray(panelsText, PanelForPage.class));
        insertRows(JSON.parseArray(relationsText, PanelWidgetRelation.class));
        insertRows(JSON.parseArray(routesText, PageRoute.class));
        entityManager.flush();
        RestResponse<?> published = appService.publishApp(app.getId());
        JSONObject publishedJson = JSON.parseObject(JSON.toJSONString(published));
        if (publishedJson == null || publishedJson.getIntValue("code") != 0) {
            String message = publishedJson == null ? "发布失败" : publishedJson.getString("message");
            throw new IllegalStateException(StringUtils.isBlank(message) ? "发布失败" : message);
        }
        app.setIsRelease(true);
        appRepository.save(app);
        AppClient client = appClientRepository.findById(app.getId()).orElse(null);
        if (client != null) {
            client.setIsRelease(true);
            appClientRepository.save(client);
        }
        JSONObject result = new JSONObject();
        result.put("id", app.getId());
        result.put("name", app.getName());
        result.put("homeUrl", app.getHomeUrl());
        return RestResponse.good(result);
    }

    private void mapGroups(JSONArray rows, Map<String, String> idMap, Set<String> reuse) {
        if (rows == null) {
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String oldId = row.getString("id");
            List<WidgetGroup> found = widgetGroupRepository.findByNameAndIsRemoved(row.getString("name"), false);
            if (found.isEmpty()) {
                idMap.put(oldId, newId());
            } else {
                idMap.put(oldId, found.get(0).getId());
                reuse.add(found.get(0).getId());
            }
        }
    }

    private void mapWidgets(JSONArray rows, Map<String, String> idMap, Set<String> reuse) {
        if (rows == null) {
            return;
        }
        List<Widget> existing = widgetRepository.findAllByIsRemovedFalse();
        for (int i = 0; i < rows.size(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String oldId = row.getString("id");
            Widget match = matchWidget(existing, row.getString("name"), row.getString("widgetName"));
            if (match == null) {
                idMap.put(oldId, newId());
            } else {
                idMap.put(oldId, match.getId());
                reuse.add(match.getId());
            }
        }
    }

    private Widget matchWidget(List<Widget> existing, String name, String widgetName) {
        for (Widget widget : existing) {
            if (StringUtils.isNotBlank(name) && name.equals(widget.getName())) {
                return widget;
            }
        }
        for (Widget widget : existing) {
            if (StringUtils.isNotBlank(widgetName) && widgetName.equals(widget.getWidgetName())) {
                return widget;
            }
        }
        return null;
    }

    private void mapThemes(JSONArray rows, Map<String, String> idMap, Set<String> reuse) {
        if (rows == null) {
            return;
        }
        List<Theme> existing = themeRepository.findAll();
        for (int i = 0; i < rows.size(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String oldId = row.getString("id");
            Theme match = null;
            for (Theme theme : existing) {
                if (!Boolean.TRUE.equals(theme.getIsRemoved()) && row.getString("name") != null
                        && row.getString("name").equals(theme.getName())) {
                    match = theme;
                    break;
                }
            }
            if (match == null) {
                idMap.put(oldId, newId());
            } else {
                idMap.put(oldId, match.getId());
                reuse.add(match.getId());
            }
        }
    }

    private void mapNew(JSONObject row, Map<String, String> idMap) {
        if (row != null && StringUtils.isNotBlank(row.getString("id"))) {
            idMap.put(row.getString("id"), newId());
        }
    }

    private void mapNew(JSONArray rows, Map<String, String> idMap) {
        if (rows == null) {
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            mapNew(rows.getJSONObject(i), idMap);
        }
    }

    private String rewrite(String json, Map<String, String> idMap) {
        if (json == null) {
            return "[]";
        }
        String text = json;
        Map<String, String> tokens = new LinkedHashMap<String, String>();
        int n = 0;
        for (Map.Entry<String, String> entry : idMap.entrySet()) {
            if (StringUtils.isBlank(entry.getKey())) {
                continue;
            }
            String token = "§" + n + "§";
            n++;
            text = text.replace(entry.getKey(), token);
            tokens.put(token, entry.getValue());
        }
        for (Map.Entry<String, String> entry : tokens.entrySet()) {
            text = text.replace(entry.getKey(), entry.getValue());
        }
        return text;
    }

    private Set<String> themeIds(String... texts) {
        Set<String> ids = new HashSet<String>();
        Pattern pattern = Pattern.compile("\"themeId\"\\s*:\\s*\"([^\"]+)\"");
        for (String text : texts) {
            if (text == null) {
                continue;
            }
            Matcher matcher = pattern.matcher(text);
            while (matcher.find()) {
                if (StringUtils.isNotBlank(matcher.group(1))) {
                    ids.add(matcher.group(1));
                }
            }
        }
        return ids;
    }

    private Set<String> fileKeys(String text) throws Exception {
        Set<String> keys = new HashSet<String>();
        Matcher matcher = FILE_NAME.matcher(text == null ? "" : text);
        while (matcher.find()) {
            String key = URLDecoder.decode(matcher.group(1), "UTF-8");
            while (key.startsWith("/")) {
                key = key.substring(1);
            }
            if (StringUtils.isNotBlank(key)) {
                keys.add(key);
            }
        }
        return keys;
    }

    private Map<String, byte[]> readZip(InputStream in) throws IOException {
        return com.cloume.maps.flexibleKanban.utils.BoundedArchive.read(in, 2048, 16 * 1024 * 1024, 64 * 1024 * 1024);
    }

    private String text(Map<String, byte[]> zip, String name) {
        byte[] bytes = zip.get(name);
        if (bytes == null) {
            return name.endsWith(".json") && !"manifest.json".equals(name) && !"app.json".equals(name) ? "[]" : "";
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private void insertRow(Object row) {
        if (row != null) {
            entityManager.unwrap(Session.class).replicate(row, ReplicationMode.OVERWRITE);
        }
    }

    private void insertRows(List<?> rows) {
        if (rows == null) {
            return;
        }
        for (Object row : rows) {
            insertRow(row);
        }
    }

    private String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
