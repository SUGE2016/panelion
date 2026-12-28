package com.cloume.maps.flexibleKanban.service.Impl;

import com.cloume.maps.flexibleKanban.response.RestResponse;
import com.cloume.maps.flexibleKanban.dao.PageRepository;
import com.cloume.maps.flexibleKanban.dao.PageRouteRepository;
import com.cloume.maps.flexibleKanban.dao.PageClientRepository;
import com.cloume.maps.flexibleKanban.model.MapsPage;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.client.MapsPageClient;
import com.cloume.maps.flexibleKanban.service.IPageService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;

import jakarta.persistence.criteria.Predicate;
import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-16:11
 */
@Service
public class PageServiceImpl implements IPageService {

    @Autowired
    private PageRepository pageRepository;

    @Autowired
    private com.cloume.maps.flexibleKanban.security.access.AppAccess access;

    @Autowired
    private PageClientRepository pageClientRepository;

    @Autowired
    private PageRouteRepository pageRouteRepository;

    @Override
    public JpaRepository<MapsPage, String> getRepository() {
        return pageRepository;
    }

    @Override
    public MapsPage create() {
        return new MapsPage();
    }

    @Override
    public Page<MapsPage> list(Boolean isRemoved, Boolean disableSelect, String name, String appId, int page, int size) {
        Sort.Order updateTimeOrder = new Sort.Order(Sort.Direction.DESC, "createdTime");
        Sort sort = Sort.by(updateTimeOrder);
        //分页
        Pageable pageable = PageRequest.of(page, size, sort);
        Specification<MapsPage> specification = this.buildIntentSpecifications(isRemoved, disableSelect, name, appId);
        var hidden = access.hiddenPages(appId);
        if (!hidden.isEmpty()) specification = specification.and((root, query, cb) -> root.get("id").in(hidden).not());
        return pageRepository.findAll(specification, pageable);
    }

    @Override
    public Page<PageRoute> findPageRoute(String appId, String pageId, String widgetId, String eventName, int page, int size) {
        Sort.Order updateTimeOrder = new Sort.Order(Sort.Direction.DESC, "createdTime");
        Sort sort = Sort.by(updateTimeOrder);
        //分页
        Pageable pageable = PageRequest.of(page, size, sort);
        Specification<PageRoute> specification = this.buildIntentSpecificationsPageRoute(appId, pageId, widgetId, eventName);
        return pageRouteRepository.findAll(specification, pageable);
    }

    @Override
    public PageRoute createdPageRoute(PageRoute body) {
        if (body.getEnabled() == null) {
            if (body.getId() != null) {
                PageRoute existing = pageRouteRepository.findById(body.getId()).orElse(null);
                body.setEnabled(existing == null || existing.getEnabled() == null ? Boolean.TRUE : existing.getEnabled());
            } else {
                body.setEnabled(Boolean.TRUE);
            }
        }
        body.setTargetString(body.getTarget().toJSONString());
        if (body.getTarget().get("appId")!=null) {
            body.setAppId(body.getTarget().get("appId").toString());
        }
        if (body.getTarget().get("pageId")!=null) {
            body.setPageId(body.getTarget().get("pageId").toString());
        }
        if (body.getTarget().get("widgetId")!=null) {
            body.setWidgetId(body.getTarget().get("widgetId").toString());
        }

        body.setDataString(body.getData().toJSONString());
        return pageRouteRepository.save(body);
    }

    @Override
    public List<MapsPage> queryByappId(String appId) {
        return pageRepository.findAllByAppId(appId);
    }

    @Override
    public List<PageRoute> queryByappIdandpageId(String appId, String pageId) {
        return pageRouteRepository.findAllByAppIdAndPageId(appId, pageId);
    }

    @Override
    public void deletePageRoute(PageRoute pageRoute) {
        String id = pageRoute.getId();
        pageRouteRepository.deletePageRoute(id);
    }

    @Override
    public PageRoute queryBywidgetId(String widgetId, String panelId) {
        return pageRouteRepository.findByWidgetIdAndPanelId(widgetId, panelId);
    }

    @Override
    public void updatePageRoute(String appId, String pageId) {
        pageRouteRepository.updatePageRoute(appId, pageId);
    }

    @Override
    public Page<MapsPageClient> findMapsPageVolist(Boolean isRemoved, Boolean disableSelect, String name, String appId, int page, int size) {
        Sort.Order updateTimeOrder = new Sort.Order(Sort.Direction.DESC, "createdTime");
        Sort sort = Sort.by(updateTimeOrder);
        //分页
        Pageable pageable = PageRequest.of(page, size, sort);
        Specification<MapsPageClient> specification = this.buildIntentSpecificationsVo(isRemoved, disableSelect, name, appId);
        var hidden = access.hiddenPages(appId);
        if (!hidden.isEmpty()) specification = specification.and((root, query, cb) -> root.get("id").in(hidden).not());
        return pageClientRepository.findAll(specification, pageable);
    }

    @Override
    public RestResponse<?> deleteByPageRouteId(String id) {
        pageRouteRepository.deletePageRoute(id);
        return RestResponse.good("ok");
    }

    /**
     * 根据事件名称和widgetID查询
     * @param eventName
     * @param widgetId
     * @return
     */
    @Override
    public PageRoute queryByEventNameAndWidgetId(String eventName, String widgetId) {
        return pageRouteRepository.findPageRouteByEventNameAndWidgetIdAndIsRemovedIsFalse(eventName,widgetId);
    }


    public Specification<PageRoute> buildIntentSpecificationsPageRoute(String appId, String pageId, String widgetId, String eventName) {
        return (Specification<PageRoute>) (root, criteriaQuery, criteriaBuilder) -> {
            Predicate predicate = criteriaBuilder.and(criteriaBuilder.equal(root.get("isRemoved"), false));
            if (StringUtils.isNotEmpty(appId)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("appId"), appId));
            }
            if (StringUtils.isNotEmpty(pageId)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("pageId"), pageId));
            }
            if (StringUtils.isNotEmpty(widgetId)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("widgetId"), widgetId));
            }
            if (StringUtils.isNotEmpty(eventName)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.like(root.get("eventName"), "%" + eventName + "%"));
            }
            return predicate;
        };
    }

    public Specification<MapsPage> buildIntentSpecifications(Boolean isRemoved, Boolean disableSelect, String name, String appId) {
        return (Specification<MapsPage>) (root, criteriaQuery, criteriaBuilder) -> {
            Predicate predicate = criteriaBuilder.and(criteriaBuilder.equal(root.get("isRemoved"), isRemoved));
            if (StringUtils.isNotEmpty(name)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.like(root.get("name"), "%" + name + "%"));
            }
            if (StringUtils.isNotEmpty(appId)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("appId"), appId));
            }
            if (disableSelect) {
                predicate.getExpressions().add(criteriaBuilder.equal(root.get("disabled"), false));
            }
            return predicate;
        };
    }

    public Specification<MapsPageClient> buildIntentSpecificationsVo(Boolean isRemoved, Boolean disableSelect, String name, String appId) {
        return (Specification<MapsPageClient>) (root, criteriaQuery, criteriaBuilder) -> {
            Predicate predicate = criteriaBuilder.and(criteriaBuilder.equal(root.get("isRemoved"), isRemoved));
            if (StringUtils.isNotEmpty(name)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.like(root.get("name"), "%" + name + "%"));
            }
            if (StringUtils.isNotEmpty(appId)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.equal(root.get("appId"), appId));
            }
            if (disableSelect) {
                predicate.getExpressions().add(criteriaBuilder.equal(root.get("disabled"), false));
            }
            return predicate;
        };
    }
}
