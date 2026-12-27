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
    public RestResponse<?> publishApp(String appId) {
        try {
            App app = appRepository.getOne(appId);
            var scope = appAccess.handlerScope(appId);
            HandlerRegistry.Catalog handlers = null;
            Map<String, String> snapshots = new HashMap<>();
            // Validate every contract before changing the published snapshot or release version.
            List<MapsPage> mapsPageList = pageRepository.findAllByAppId(appId);
            Map<String, List<PageRoute>> routes = new HashMap<>();
            Map<String, List<PanelForPage>> panels = new HashMap<>();
            Map<String, List<PanelWidgetRelation>> instances = new HashMap<>();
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
            app.setIsNewVersion(false);
            Integer version = app.getReleaseVersion() == null ? 0 : app.getReleaseVersion();
            app.setReleaseVersion(version + 1);
            appRepository.save(app);
            AppClient existing = appClientRepository.findById(appId).orElse(null);
            boolean keepRelease = existing != null && Boolean.TRUE.equals(existing.getIsRelease());
            AppClient appClient = existing != null ? existing : new AppClient();
            BeanUtils.copyProperties(app, appClient);
            appClient.setIsRelease(keepRelease);
            appClientRepository.save(appClient);
            synchronizationAppTheme(app);
            //同步page表格
            for (MapsPage mapsPage : mapsPageList) {
                List<PageRoute> pageRouteList = routes.get(mapsPage.getId());
                if (pageRouteList.size() > 0) {
                    for (PageRoute pageRoute : pageRouteList) {
                        PageRouteClient pageRoutevo = new PageRouteClient();
                        BeanUtils.copyProperties(pageRoute, pageRoutevo);
                        pageRoutevo.setFromPageId(pageRoute.getPageId());
                        if (snapshots.containsKey(pageRoute.getId())) pageRoutevo.setDataString(snapshots.get(pageRoute.getId()));
                        pageRouteClientRepository.save(pageRoutevo);
                    }
                }
                List<PanelForPage> panelForPageList = panels.get(mapsPage.getId());
                if (panelForPageList.size() > 0) {
                    for (PanelForPage panelForPage : panelForPageList) {
                        List<PanelWidgetRelation> panelWidgetRelationList = instances.get(panelForPage.getId());
                        if (panelWidgetRelationList.size() > 0) {
                            for (PanelWidgetRelation panelWidgetRelation : panelWidgetRelationList) {
                                PanelWidgetRelationClient panelWidgetRelationClient = new PanelWidgetRelationClient();
                                BeanUtils.copyProperties(panelWidgetRelation, panelWidgetRelationClient);
                                panelWidgetRelationClientRepository.save(panelWidgetRelationClient);
                            }
                        }
                        PanelForPageClient panelForPageClient = new PanelForPageClient();
                        BeanUtils.copyProperties(panelForPage, panelForPageClient);
                        panelForPageClientRepository.save(panelForPageClient);
                    }
                }
                MapsPageClient mapsPageClient = new MapsPageClient();
                BeanUtils.copyProperties(mapsPage, mapsPageClient);
                pageClientRepository.save(mapsPageClient);
                //同步page使用的theme
                mapsPageClient.setOptions(JSON.parseObject(mapsPageClient.getOptionsString()));
                ThemeClient mapsPagethemeClient = new ThemeClient();
                if (mapsPage.getOptions().get("themeId") != null && !mapsPage.getOptions().get("themeId").toString().isEmpty()) {
                    String mapsPageThemeId = mapsPage.getOptions().get("themeId").toString();
                    Theme mapsPagetheme = themeRepository.getOne(mapsPageThemeId);
                    BeanUtils.copyProperties(mapsPagetheme, mapsPagethemeClient);
                    themeClientRepository.save(mapsPagethemeClient);

                }
            }
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            e.printStackTrace();
            log.error("err:{}", e.getMessage());
            return RestResponse.bad(-400, "发版app失败");
        }
        return RestResponse.good("ok");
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
