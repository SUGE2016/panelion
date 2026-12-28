package com.cloume.maps.flexibleKanban.service.Impl;

import com.alibaba.fastjson.JSON;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.model.*;
import com.cloume.maps.flexibleKanban.model.client.*;
import com.cloume.maps.flexibleKanban.service.IAppService;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import jakarta.persistence.criteria.Predicate;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * @ClassName AppServiceImpl
 * @Description
 * @Author gyy
 * @Date 2022/9/28 15:16
 */
@Service
@Log4j2
public class AppServiceImpl implements IAppService {

    @Autowired
    private com.cloume.maps.flexibleKanban.security.access.AppAccess appAccess;

    @Autowired
    private HandlerRegistry handlerRegistry;

    @Autowired
    private AppRepository appRepository;

    @Autowired
    private ThemeClientRepository themeClientRepository;

    @Autowired
    private ThemeRepository themeRepository;

    @Autowired
    private AppClientRepository appClientRepository;

    @Autowired
    private PageRepository pageRepository;

    @Autowired
    private PageRouteRepository pageRouteRepository;

    @Autowired
    private PageRouteClientRepository pageRouteClientRepository;

    @Autowired
    private PageClientRepository pageClientRepository;

    @Autowired
    private PanelForPageRepository panelForPageRepository;

    @Autowired
    private PanelForPageClientRepository panelForPageClientRepository;

    @Autowired
    private PanelWidgetRelationRepository panelWidgetRelationRepository;

    @Autowired
    private WidgetRepository widgetRepository;

    @Autowired
    private PanelWidgetRelationClientRepository panelWidgetRelationClientRepository;

    @Override
    public JpaRepository<App, String> getRepository() {
        return appRepository;
    }

    @Override
    public App create() {
        return new App();
    }


    private static <T> Page<T> slicePage(List<T> all, int page, int size, Sort sort) {
        int safeSize = Math.max(size, 1);
        int safePage = Math.max(page, 0);
        int from = Math.min(safePage * safeSize, all.size());
        int to = Math.min(from + safeSize, all.size());
        return new PageImpl<>(all.subList(from, to), PageRequest.of(safePage, safeSize, sort), all.size());
    }

    private static Sort appListSort() {
        return Sort.by(
                new Sort.Order(Sort.Direction.DESC, "createdTime"),
                new Sort.Order(Sort.Direction.ASC, "id"));
    }

    @Override
    public Page<App> list(Boolean isRemoved, Boolean isRelease, String name, int page, int size, String appType) {
        Sort sort = appListSort();
        Specification<App> specification = isRelease
                ? this.buildIntentSpecificationsHome(isRemoved, isRelease, name, appType)
                : this.buildIntentSpecificationsApp(isRemoved, name, appType);
        if (appAccess != null) {
            List<String> allowed = appAccess.readableApps();
            if (allowed != null) specification = specification.and((root, query, cb) -> root.get("id").in(allowed));
        }
        return slicePage(appRepository.findAll(specification, sort), page, size, sort);
    }


    //同步app使用的theme
    public void synchronizationAppTheme(App app) {
        app.setStats(JSON.parseObject(app.getStatsString()));
        ThemeClient themeClient = new ThemeClient();
        if (app.getStats().get("themeId") != null && !app.getStats().get("themeId").toString().isEmpty()) {
            String themeId = app.getStats().get("themeId").toString();
            Theme theme = themeRepository.getOne(themeId);
            BeanUtils.copyProperties(theme, themeClient);
            themeClientRepository.save(themeClient);
        }
    }

    @Override
    @Transactional
    public RestResponse<?> publishApp(String appId) {
        if (appAccess.requiresApproval(appId)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Use the validated approval workflow");
        }
        try {
            appRepository.lockPublication(appId);
            App app = appRepository.getOne(appId);
            var scope = appAccess.handlerScope(appId);
            HandlerRegistry.Catalog handlers = null;
            Map<String, String> snapshots = new HashMap<>();
            // Validate every contract before changing the published snapshot or release version.
            List<MapsPage> mapsPageList = pageRepository.findAllByAppId(appId);
            Map<String, List<PageRoute>> routes = new HashMap<>();
            Map<String, List<PanelForPage>> panels = new HashMap<>();
            Map<String, List<PanelWidgetRelation>> instances = new HashMap<>();
            Map<String, LocalInputs> portsByPage = new HashMap<>();
            for (MapsPage page : mapsPageList) {
                List<PanelForPage> pagePanels = panelForPageRepository.findAllByPageId(page.getId());
                panels.put(page.getId(), pagePanels);
                List<PanelWidgetRelation> rows = new ArrayList<>();
                for (PanelForPage panel : pagePanels) {
                    List<PanelWidgetRelation> items = panelWidgetRelationRepository.findAllByPanelId(panel.getId());
                    instances.put(panel.getId(), items);
                    if (!Boolean.TRUE.equals(panel.getIsRemoved())) rows.addAll(items);
                }
                var ports = new LocalInputs(id -> widgetRepository.findById(id).orElse(null));
                try {
                    ports.validate(rows, scope);
                    if (!Boolean.TRUE.equals(page.getIsRemoved()) && !Boolean.TRUE.equals(page.getDisabled()))
                        portsByPage.put(page.getId(), ports);
                } catch (IllegalArgumentException invalid) {
                    return RestResponse.bad(-400, invalid.getMessage());
                }
                List<PageRoute> pageRoutes = pageRouteRepository.findAllByAppIdAndPageId(appId, page.getId());
                routes.put(page.getId(), pageRoutes);
                for (PageRoute route : pageRoutes) {
                    if (Boolean.TRUE.equals(route.getIsRemoved())) continue;
                    var config = JSON.parseObject(route.getDataString());
                    if (!Boolean.FALSE.equals(route.getEnabled())) {
                        if (handlers == null) handlers = handlerRegistry.catalog();
                        var handler = handlers.require(scope, route.getHandler());
                        if (handler.hasContract()) {
                            snapshots.put(route.getId(), ports.snapshot(handler, config));
                            continue;
                        }
                    }
                    com.cloume.maps.flexibleKanban.workflow.routing.WorkflowSchema.contract(config);
                }
            }
            for (var entry : routes.entrySet()) {
                for (var route : entry.getValue()) {
                    if (Boolean.TRUE.equals(route.getIsRemoved()) || Boolean.FALSE.equals(route.getEnabled())) continue;
                    var config = JSON.parseObject(route.getDataString());
                    if (!"broadcast".equals(com.cloume.maps.flexibleKanban.workflow.routing.WorkflowSchema.delivery(config))) continue;
                    var targets = config.getJSONObject("broadcastTargets");
                    for (String id : targets.keySet()) {
                        if (id.equals(entry.getKey()) || !portsByPage.containsKey(id))
                            return RestResponse.bad(-400, "Invalid broadcast page");
                        portsByPage.get(id).checkOutputs(targets.getJSONObject(id));
                    }
                }
            }
            app.setIsNewVersion(false);
            Integer version = app.getReleaseVersion() == null ? 0 : app.getReleaseVersion();
            app.setReleaseVersion(version + 1);
            appRepository.save(app);
            writeSnapshot(app, app.getReleaseVersion(), mapsPageList,
                    routes.values().stream().flatMap(List::stream).toList(),
                    panels.values().stream().flatMap(List::stream).toList(),
                    instances.values().stream().flatMap(List::stream).toList(), snapshots);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            log.error("App publication failed", e);
            return RestResponse.bad(-400, "发版app失败");
        }
        return RestResponse.good("ok");
    }

    // A rollback may predate whole pages or individual bindings. Retire their client rows only.
    void retireMissing(WorkflowDrafts.Draft snapshot) {
        var pages = ids(snapshot.pages());
        var routes = ids(snapshot.routes());
        var panels = ids(snapshot.panels());
        var instances = ids(snapshot.instances());
        String appId = snapshot.app().getId();
        for (var page : pageClientRepository.findAllByAppId(appId)) {
            if (!pages.contains(page.getId())) page.setIsRemoved(true);
            for (var route : pageRouteClientRepository.findAllByAppIdAndFromPageId(appId, page.getId()))
                if (!routes.contains(route.getId())) route.setIsRemoved(true);
            for (var panel : panelForPageClientRepository.findAllByPageId(page.getId())) {
                if (!panels.contains(panel.getId())) panel.setIsRemoved(true);
                for (var item : panelWidgetRelationClientRepository.findAllByPanelId(panel.getId()))
                    if (!instances.contains(item.getId())) item.setIsRemoved(true);
            }
        }
    }

    private static java.util.Set<String> ids(List<? extends BaseResource> rows) {
        return rows.stream().map(BaseResource::getId).collect(java.util.stream.Collectors.toSet());
    }

    // Shared by Creator publishing and validated releases. Never copy the enabled flag from history.
    void writeSnapshot(App app, int version, List<MapsPage> pages, List<PageRoute> routes,
                       List<PanelForPage> panels, List<PanelWidgetRelation> instances,
                       Map<String, String> snapshots) {
        AppClient client = appClientRepository.findById(app.getId()).orElseGet(AppClient::new);
        boolean enabled = Boolean.TRUE.equals(client.getIsRelease());
        BeanUtils.copyProperties(app, client);
        client.setReleaseVersion(version);
        client.setIsRelease(enabled);
        appClientRepository.save(client);
        synchronizationAppTheme(app);
        for (PageRoute route : routes) {
            PageRouteClient row = new PageRouteClient();
            BeanUtils.copyProperties(route, row);
            row.setFromPageId(route.getPageId());
            if (snapshots.containsKey(route.getId())) row.setDataString(snapshots.get(route.getId()));
            pageRouteClientRepository.save(row);
        }
        for (PanelWidgetRelation instance : instances) {
            PanelWidgetRelationClient row = new PanelWidgetRelationClient();
            BeanUtils.copyProperties(instance, row);
            panelWidgetRelationClientRepository.save(row);
        }
        for (PanelForPage panel : panels) {
            PanelForPageClient row = new PanelForPageClient();
            BeanUtils.copyProperties(panel, row);
            panelForPageClientRepository.save(row);
        }
        for (MapsPage page : pages) {
            MapsPageClient row = new MapsPageClient();
            BeanUtils.copyProperties(page, row);
            pageClientRepository.save(row);
            var options = JSON.parseObject(page.getOptionsString());
            String themeId = options == null ? null : options.getString("themeId");
            if (StringUtils.isNotBlank(themeId)) {
                ThemeClient theme = new ThemeClient();
                BeanUtils.copyProperties(themeRepository.getOne(themeId), theme);
                themeClientRepository.save(theme);
            }
        }
    }

    @Override
    public Page<AppClient> findAppVolist(Boolean isRemoved, Boolean isRelease, String name, int page, int size, String appType) {
        Sort sort = appListSort();
        Specification<AppClient> specification = this.buildIntentSpecificationsHomeVo(isRemoved, isRelease, name, appType);
        if (appAccess != null) {
            List<String> allowed = appAccess.readableApps();
            if (allowed != null) specification = specification.and((root, query, cb) -> root.get("id").in(allowed));
        }
        return slicePage(appClientRepository.findAll(specification, sort), page, size, sort);
    }

    @Override
    public List<PanelForPage> findAllPanelByPageId(String id) {
        return panelForPageRepository.findAllByPageId(id);//查询page下的panel
    }

    @Override
    public List<PanelWidgetRelation> findAllWidgetByPanelId(String id) {
        return panelWidgetRelationRepository.findAllByPanelId(id);
    }

    @Override
    @Transactional
    public RestResponse<?> updateApp(String appId, App body, Long expectedVersion) {
        if (body == null || StringUtils.isBlank(body.getName())) {
            return RestResponse.bad(-400, "应用名称不能为空");
        }
        body.setName(body.getName().trim());
        if (appRepository.claimEdit(appId, expectedVersion, System.currentTimeMillis()) != 1) {
            return RestResponse.bad(-409, "应用已更新或移除，请重新加载后再编辑");
        }
        App app = appRepository.findById(appId).orElseThrow();
        try {
            boolean wasRelease = Boolean.TRUE.equals(app.getIsRelease());
            boolean wantRelease = Boolean.TRUE.equals(body.getIsRelease());
            Integer keepVersion = app.getReleaseVersion();
            Boolean keepNewVersion = app.getIsNewVersion();
            AppClient appClient = appClientRepository.findById(appId).orElse(null);
            if (!wasRelease && wantRelease && appClient == null) {
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                return RestResponse.bad(-400, "请先发布");
            }
            body.setStatsString(body.getStats().toJSONString());
            body.setCreatedTime(app.getCreatedTime());
            body.setLastUpdateTime(app.getLastUpdateTime());
            body.setIsRemoved(app.getIsRemoved());
            app = (App) app.update(body);
            app.setReleaseVersion(keepVersion);
            if (wasRelease && wantRelease) {
                app.setIsNewVersion(true);
            } else if (wasRelease && !wantRelease) {
                app.setIsNewVersion(false);
            } else {
                app.setIsNewVersion(keepNewVersion);
            }
            appRepository.save(app);
            if (appClient != null && wasRelease != wantRelease) {
                appClient.setIsRelease(wantRelease);
                appClientRepository.save(appClient);
            }
        } catch (Exception e) {
            log.error("err:{}", e.getMessage());
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return RestResponse.bad(-400, "修改app失败");
        }

        return RestResponse.good(app);
    }

    @Override
    public void deleteAppVoResult(String appId) {
        appClientRepository.deleteAppVoById(appId);
        List<MapsPageClient> mapsPageList = pageClientRepository.findAllByAppId(appId);
        //循环删除page
        if (mapsPageList.size() > 0) {
            for (MapsPageClient page : mapsPageList) {
                List<PanelForPageClient> panelForPageList = panelForPageClientRepository.findAllByPageId(page.getId());//删除page下的panel
                if (panelForPageList.size() > 0) {
                    for (PanelForPageClient panelForPage : panelForPageList) {
                        List<PanelWidgetRelationClient> panelWidgetRelationList = panelWidgetRelationClientRepository.findAllByPanelId(panelForPage.getId());//查询panel下的widget
                        if (panelWidgetRelationList.size() > 0) {
                            for (PanelWidgetRelationClient panelWidgetRelation : panelWidgetRelationList) {
                                panelWidgetRelationClientRepository.deletePanelWidgetRelationVoById(panelWidgetRelation.getId());
                            }
                        }
                        panelForPageClientRepository.deletePanelForPageVoById(panelForPage.getId());
                    }
                }
                pageClientRepository.deleteMapsPageVoById(page.getId());
                List<PageRouteClient> pageRouteList = pageRouteClientRepository.findAllByAppIdAndFromPageId(appId, page.getId());
                //删除app和page之间的路由关系
                if (pageRouteList.size() > 0) {
                    for (PageRouteClient pageRoute : pageRouteList) {
                        pageRouteClientRepository.deletePageRouteVoById(pageRoute.getId());
                    }
                }
            }
        }
    }

    @Override
    public RestResponse<?> createApp(App body) {
        if (body == null || StringUtils.isBlank(body.getName())) {
            return RestResponse.bad(-400, "应用名称不能为空");
        }
        try {
            body.setName(body.getName().trim());
            body.setStatsString(body.getStats().toJSONString());
            if (Boolean.TRUE.equals(body.getIsRelease())) {
                return RestResponse.bad(-400, "请先发布");
            }
            body.setIsRelease(false);
            App app = appRepository.save(body);
            return RestResponse.good(app);
        } catch (Exception e) {
            return RestResponse.bad(-400, "创建失败");
        }
    }


    public Specification<App> buildIntentSpecificationsApp(Boolean isRemoved, String name, String appType) {
        return (Specification<App>) (root, criteriaQuery, criteriaBuilder) -> {
            Predicate predicate = criteriaBuilder.and(criteriaBuilder.equal(root.get("isRemoved"), isRemoved));
            if (StringUtils.isNotEmpty(name)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.like(root.get("name"), "%" + name + "%"));
            }
            if (StringUtils.isNotEmpty(appType)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("appType"), appType));
            }
            return predicate;
        };
    }

    public Specification<App> buildIntentSpecificationsHome(Boolean isRemoved, Boolean isRelease, String name, String appType) {
        return (Specification<App>) (root, criteriaQuery, criteriaBuilder) -> {
            Predicate predicate = criteriaBuilder.and(criteriaBuilder.equal(root.get("isRemoved"), isRemoved));

            if (StringUtils.isNotEmpty(name)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.like(root.get("name"), "%" + name + "%"));
            }
            if (StringUtils.isNotEmpty(appType)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("appType"), appType));
            }
            if (isRelease) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("isRelease"), isRelease));
            }
            return predicate;
        };
    }

    public Specification<AppClient> buildIntentSpecificationsHomeVo(Boolean isRemoved, Boolean isRelease, String name, String appType) {
        return (Specification<AppClient>) (root, criteriaQuery, criteriaBuilder) -> {
            Predicate predicate = criteriaBuilder.and(criteriaBuilder.equal(root.get("isRemoved"), isRemoved));

            if (StringUtils.isNotEmpty(name)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.like(root.get("name"), "%" + name + "%"));
            }
            if (isRelease) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("isRelease"), isRelease));
            }
            if (StringUtils.isNotEmpty(appType)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("appType"), appType));
            }
            return predicate;
        };
    }
}
