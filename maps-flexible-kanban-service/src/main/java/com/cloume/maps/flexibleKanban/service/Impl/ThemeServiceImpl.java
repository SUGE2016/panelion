package com.cloume.maps.flexibleKanban.service.Impl;

import com.alibaba.fastjson.JSON;
import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.dao.AppRepository;
import com.cloume.maps.flexibleKanban.dao.PageRepository;
import com.cloume.maps.flexibleKanban.dao.ThemeRepository;
import com.cloume.maps.flexibleKanban.dao.ThemeClientRepository;
import com.cloume.maps.flexibleKanban.model.App;
import com.cloume.maps.flexibleKanban.model.MapsPage;
import com.cloume.maps.flexibleKanban.model.Theme;
import com.cloume.maps.flexibleKanban.model.client.ThemeClient;
import com.cloume.maps.flexibleKanban.service.IThemeService;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;

import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;

@Service
@Log4j2
public class ThemeServiceImpl implements IThemeService {

    @Autowired
    private ThemeRepository themeRepository;
    @Autowired
    private ThemeClientRepository themeClientRepository;

    @Autowired
    private AppRepository appRepository;

    @Autowired
    private PageRepository pageRepository;

    @Override
    public JpaRepository<Theme, String> getRepository() {
        return themeRepository;
    }

    @Override
    public Theme create() {
        return new Theme();
    }


    @Override
    public RestResponse<?> editTheme(Theme body) {
        try {
            body.setGlobalString(body.getGlobal().toJSONString());
            Theme theme = save(body);
            updateAppisNewVersionTrue(theme);
            return RestResponse.result(0, "success", theme);
        }catch (Exception e){
            log.error("修改配色主题失败{}",e.getMessage());
            return RestResponse.bad(-400,"修改配色主题失败",null);
        }
    }

    //主题变化后修改绑定使用这个主题page的app状态为待发布
    //主题变化后修改绑定使用这个主题app状态为待发布
    public void updateAppisNewVersionTrue(Theme theme) {
        List<MapsPage> pageList = pageRepository.findAllByIsRemovedFalse();
        List<App> appList = appRepository.findAllByIsRemovedFalse();
        if (!pageList.isEmpty()) {
            for (MapsPage mapsPage : pageList) {
                mapsPage.setOptions(JSON.parseObject(mapsPage.getOptionsString()));
                if (mapsPage.getOptions() != null && mapsPage.getOptions().get("themeId") != null) {
                    String themeId = mapsPage.getOptions().get("themeId").toString();
                    App app = appRepository.getOne(mapsPage.getAppId());
                    if (themeId.equals(theme.getId()) && app.getReleaseVersion() > 0 && app.getIsRelease()) {
                        //修改了page后App的新版本状态改为true
                        app.setIsNewVersion(true);
                        appRepository.save(app);
                    }
                }
            }
        }
        //主题变化后修改绑定使用这个主题app状态为待发布
        if (!appList.isEmpty()) {
            for (App app : appList) {
                app.setStats(JSON.parseObject(app.getStatsString()));
                if (app.getStats() != null && app.getStats().get("themeId") != null) {
                    String themeId = app.getStats().get("themeId").toString();
                    if (themeId.equals(theme.getId()) && app.getReleaseVersion() > 0 && app.getIsRelease()) {
                        //修改了page后App的新版本状态改为true
                        app.setIsNewVersion(true);
                        appRepository.save(app);
                    }
                }
            }
        }

    }


    @Override
    public List<Theme> findAllThemes(String name, Boolean isRemoved) {
        Specification<Theme> specification = (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (!name.isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("name").as(String.class), "%" + name + "%"));
            }

            if (null != isRemoved && !isRemoved) {
                predicates.add(criteriaBuilder.and(criteriaBuilder.equal(root.get("isRemoved"), false)));
            }
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };
        return themeRepository.findAll(specification);
    }

    @Override
    public RestResponse<?> deleteTheme(String id) {
        try {
            Theme theme = themeRepository.getOne(id);
            if (!theme.getId().isEmpty()) {
                //判断当前主题是否被绑定，则不删除
                Boolean binDing = isBinDing(theme);
                if (binDing){
                    return RestResponse.bad(-400, "当前配色主题被选中无法删除", null);
                }
                themeRepository.delete(theme);
                ThemeClient one = themeClientRepository.getOne(id);
                themeClientRepository.delete(one);
            } else {
                return RestResponse.bad(-402, "无效参数", null);
            }
        } catch (Exception e) {
            log.error("err:{}", e.getMessage());
            return RestResponse.bad(-400, "删除配色主题失败", null);
        }
        return RestResponse.good("success");
    }

    //判断当前主题是否被绑定，则不删除
    public Boolean isBinDing(Theme theme) {
        List<MapsPage> pageList = pageRepository.findAllByIsRemovedFalse();
        List<App> appList = appRepository.findAllByIsRemovedFalse();
        if (!pageList.isEmpty()) {
            for (MapsPage mapsPage : pageList) {
                mapsPage.setOptions(JSON.parseObject(mapsPage.getOptionsString()));
                if (mapsPage.getOptions() != null && mapsPage.getOptions().get("themeId") != null && !"".equals(mapsPage.getOptions().get("themeId").toString())) {
                    String themeId = mapsPage.getOptions().get("themeId").toString();
                    App app = appRepository.getOne(mapsPage.getAppId());
                    if (themeId.equals(theme.getId()) && app.getReleaseVersion() > 0 && app.getIsRelease()) {
                       return true;
                    }
                }
            }
        }
        //主题变化后修改绑定使用这个主题app状态为待发布
        if (!appList.isEmpty()) {
            for (App app : appList) {
                app.setStats(JSON.parseObject(app.getStatsString()));
                if (app.getStats() != null && app.getStats().get("themeId") != null && !"".equals(app.getStats().get("themeId").toString())) {
                    String themeId = app.getStats().get("themeId").toString();
                    if (themeId.equals(theme.getId()) && app.getReleaseVersion() > 0 && app.getIsRelease()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}