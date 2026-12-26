package com.cloume.maps.flexibleKanban.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.AppRepository;
import com.cloume.maps.flexibleKanban.dao.ViewerShellEmbedRepository;
import com.cloume.maps.flexibleKanban.model.ViewerShellEmbed;
import com.cloume.maps.flexibleKanban.model.view.ShellEmbedItemView;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;

import jakarta.annotation.Resource;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class ViewerShellEmbedService {
    public static final String DEFAULT_SCOPE = "site";
    private static final String DEFAULT_ICON = "iconfont icon-page";
    @Resource private ViewerShellEmbedRepository repository;

    @Resource private AppAccess access;
    @Resource private AppRepository apps;

    private final Set<String> origins = new HashSet<>();

    public ViewerShellEmbedService(@Value("${kanban.shell-embed.origins:}") String allowed) {
        for (String raw : allowed.split(",")) {
            if (raw.isBlank()) continue;
            URI uri = URI.create(raw.trim());
            if (!Set.of("", "/").contains(uri.getRawPath())
                    || uri.getRawQuery() != null
                    || uri.getRawFragment() != null)
                throw new IllegalArgumentException("Expected an origin");
            origins.add(origin(uri));
        }
    }

    private static String origin(URI uri) {
        String host = StringUtils.lowerCase(uri.getHost(), Locale.ROOT);
        String scheme = StringUtils.lowerCase(uri.getScheme(), Locale.ROOT);
        if (host == null
                || uri.getRawUserInfo() != null
                || uri.getPort() > 65535
                || uri.getPort() == 0) throw new IllegalArgumentException("Invalid embed URL");
        boolean local = Set.of("localhost", "127.0.0.1", "[::1]").contains(host);
        if (!"https".equals(scheme) && !(local && "http".equals(scheme)))
            throw new IllegalArgumentException("HTTPS required");
        int port = uri.getPort() < 0 ? ("https".equals(scheme) ? 443 : 80) : uri.getPort();
        return scheme + "://" + host + ":" + port;
    }

    private boolean allowed(ShellEmbedItemView item) {
        String app = item.getAppId();
        if (StringUtils.isBlank(app)
                ? access.controlled()
                : apps.findById(app).filter(a -> !Boolean.TRUE.equals(a.getIsRemoved())).isEmpty())
            return false;
        Object src = item.getEmbed().get("src");
        if (!(src instanceof String url)) return false;
        try {
            return origins.contains(origin(URI.create(url)));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public List<ShellEmbedItemView> list(String scopeKey, Boolean visibleOnly) {
        boolean admin = access.admin();
        String scope = normalizeScope(scopeKey);
        if (!admin && !DEFAULT_SCOPE.equals(scope)) AppAccess.deny();
        List<ShellEmbedItemView> out = new ArrayList<>();
        for (ViewerShellEmbed row :
                repository.findByScopeKeyAndIsRemovedFalseOrderBySortOrderAscCreatedTimeAsc(
                        scope)) {
            ShellEmbedItemView item = toView(row);
            if (!admin || Boolean.TRUE.equals(visibleOnly)) {
                if (!item.getVisible()
                        || item.isBlocked()
                        || !access.allowsCurrent(item.getAppId(), AppAccess.Operation.read))
                    continue;
            }
            out.add(item);
        }
        return out;
    }

    @Transactional
    public ShellEmbedItemView create(ShellEmbedItemView body, String scopeKey) {
        access.requireAdmin();
        String scope = normalizeScope(scopeKey);
        ShellEmbedItemView item = normalizeItem(body, true);
        ViewerShellEmbed row =
                repository.findByScopeKeyAndMenuKey(scope, item.getId()).orElse(null);
        if (row != null && !Boolean.TRUE.equals(row.getIsRemoved()))
            throw new IllegalArgumentException();
        if (row == null) row = new ViewerShellEmbed();
        row.setScopeKey(scope);
        apply(row, item);
        var existing =
                repository.findByScopeKeyAndIsRemovedFalseOrderBySortOrderAscCreatedTimeAsc(scope);
        int next = existing.stream().mapToInt(ViewerShellEmbed::getSortOrder).max().orElse(-1) + 1;
        row.setSortOrder(item.getSortOrder() == null ? next : item.getSortOrder());
        return toView(repository.save(row));
    }

    private ViewerShellEmbed find(String scope, String id) {
        return repository
                .findByScopeKeyAndMenuKey(scope, id)
                .filter(row -> !Boolean.TRUE.equals(row.getIsRemoved()))
                .orElseThrow(IllegalArgumentException::new);
    }

    @Transactional
    public ShellEmbedItemView update(String menuId, ShellEmbedItemView body, String scopeKey) {
        access.requireAdmin();
        ViewerShellEmbed row = find(normalizeScope(scopeKey), menuId);
        ShellEmbedItemView item = normalizeItem(body, false);
        apply(row, item);
        if (item.getSortOrder() != null) row.setSortOrder(item.getSortOrder());
        return toView(repository.save(row));
    }

    @Transactional
    public void delete(String menuId, String scopeKey) {
        access.requireAdmin();
        ViewerShellEmbed row = find(normalizeScope(scopeKey), menuId);
        row.setIsRemoved(true);
        row.setLastUpdateTime(System.currentTimeMillis());
    }

    @Transactional
    public List<ShellEmbedItemView> replaceAll(List<ShellEmbedItemView> items, String scopeKey) {
        access.requireAdmin();
        String scope = normalizeScope(scopeKey);
        Set<String> ids = new HashSet<>();
        int order = 0;
        for (ShellEmbedItemView raw : items) {
            ShellEmbedItemView item = normalizeItem(raw, true);
            if (!ids.add(item.getId())) throw new IllegalArgumentException();
            ViewerShellEmbed row =
                    repository
                            .findByScopeKeyAndMenuKey(scope, item.getId())
                            .orElseGet(ViewerShellEmbed::new);
            row.setScopeKey(scope);
            apply(row, item);
            row.setSortOrder(order++);
            repository.save(row);
        }
        for (ViewerShellEmbed row :
                repository.findByScopeKeyAndIsRemovedFalseOrderBySortOrderAscCreatedTimeAsc(
                        scope)) {
            if (!ids.contains(row.getMenuKey())) row.setIsRemoved(true);
        }
        return list(scope, false);
    }

    private void apply(ViewerShellEmbed row, ShellEmbedItemView item) {
        row.setIsRemoved(false);
        row.setLastUpdateTime(System.currentTimeMillis());
        row.setAppId(item.getAppId());
        row.setMenuKey(item.getId());
        row.setName(item.getName());
        row.setIcon(item.getIcon());
        row.setVisible(item.getVisible() == null || item.getVisible());
        row.setEmbedJson(item.getEmbed().toJSONString());
    }

    private ShellEmbedItemView toView(ViewerShellEmbed row) {
        ShellEmbedItemView v = new ShellEmbedItemView();
        v.setAppId(row.getAppId());
        v.setId(row.getMenuKey());
        v.setName(row.getName());
        v.setIcon(StringUtils.defaultIfBlank(row.getIcon(), DEFAULT_ICON));
        v.setVisible(row.getVisible() == null || row.getVisible());
        v.setSortOrder(row.getSortOrder());
        try {
            v.setEmbed(JSON.parseObject(row.getEmbedJson()));
        } catch (Exception ex) {
            v.setEmbed(new JSONObject());
        }
        if (v.getEmbed() == null) {
            v.setEmbed(new JSONObject());
        }
        v.setBlocked(!allowed(v));
        return v;
    }

    private ShellEmbedItemView normalizeItem(ShellEmbedItemView body, boolean allowNewId) {
        if (body == null) {
            throw new IllegalArgumentException("body required");
        }
        ShellEmbedItemView item = new ShellEmbedItemView();
        String id = StringUtils.trimToEmpty(body.getId());
        if (StringUtils.isBlank(id)) {
            if (!allowNewId) {
                throw new IllegalArgumentException("id required");
            }
            id = UUID.randomUUID().toString().replace("-", "");
        }
        if (!id.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,127}")) throw new IllegalArgumentException();
        item.setAppId(StringUtils.trimToNull(body.getAppId()));
        item.setId(id);
        item.setName(StringUtils.trimToEmpty(body.getName()));
        if (StringUtils.isBlank(item.getName())) {
            throw new IllegalArgumentException("name required");
        }
        String icon = StringUtils.trimToEmpty(body.getIcon());
        item.setIcon(StringUtils.isNotBlank(icon) ? icon : DEFAULT_ICON);
        item.setVisible(body.getVisible() == null || body.getVisible());
        item.setSortOrder(body.getSortOrder());
        item.setEmbed(normalizeEmbed(body.getEmbed()));
        if (item.getName().length() > 255 || item.getIcon().length() > 255 || !allowed(item))
            throw new IllegalArgumentException();
        return item;
    }

    private JSONObject normalizeEmbed(JSONObject embed) {
        JSONObject base = embed != null ? embed : new JSONObject();
        if (!base.containsKey("params")) {
            base.put("params", JSON.parseArray("[{\"key\":\"embed\",\"value\":\"1\"}]"));
        }
        if (!base.containsKey("sandbox")) {
            base.put(
                    "sandbox",
                    "allow-scripts allow-same-origin allow-forms allow-popups"
                        + " allow-popups-to-escape-sandbox");
        }
        base.remove("tokenKey");
        base.remove("tokenSource");
        return base;
    }

    private String normalizeScope(String scopeKey) {
        return StringUtils.isNotBlank(scopeKey) ? scopeKey.trim() : DEFAULT_SCOPE;
    }
}
