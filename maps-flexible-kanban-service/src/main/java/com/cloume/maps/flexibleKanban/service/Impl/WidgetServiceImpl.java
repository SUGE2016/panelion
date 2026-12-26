package com.cloume.maps.flexibleKanban.service.Impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.WidgetRepository;
import com.cloume.maps.flexibleKanban.model.PageRoute;
import com.cloume.maps.flexibleKanban.model.Widget;
import com.cloume.maps.flexibleKanban.model.view.WidgetView;
import com.cloume.maps.flexibleKanban.model.vo.EventVo;
import com.cloume.maps.flexibleKanban.handler.EventResult;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.service.IPageService;
import com.cloume.maps.flexibleKanban.service.IWidgetService;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import jakarta.persistence.criteria.Predicate;
import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-16:14
 */
@Log4j2
@Service
public class WidgetServiceImpl implements IWidgetService {

    @Autowired
    private WidgetRepository widgetRepository;

    @Resource
    private IPageService iPageService;

    @Autowired
    private HandlerRegistry handlerRegistry;

    @Override
    public JpaRepository<Widget, String> getRepository() {
        return widgetRepository;
    }

    @Override
    public Widget create() {
        return new Widget();
    }

    @Override
    public List<Widget> findByGroup(String group) {
        return widgetRepository.findAllByGroupNameLikeAndIsRemovedFalseOrderByCreatedTimeDesc("%" + group + "%");
    }

    @Override
    public WidgetView toView(Widget widget) {
        WidgetView newWidget = new WidgetView();
        newWidget.setId(widget.getId());
        newWidget.setStyles(JSON.parseObject(widget.getStylesString()));
        JSONObject catalog = JSON.parseObject(widget.getEventsString());
        if (catalog == null) {
            catalog = new JSONObject();
        }
        newWidget.setEvents(catalog);
        if (catalog.get("emits") instanceof JSONArray) {
            newWidget.setEmits(catalog.getJSONArray("emits"));
        }
        if (catalog.get("listens") instanceof JSONArray) {
            newWidget.setListens(catalog.getJSONArray("listens"));
        }
        newWidget.setProperties(JSON.parseObject(widget.getPropertiesString()));
        newWidget.setControls(JSON.parseObject(widget.getControlsString()));
        newWidget.setOptions(JSON.parseArray(widget.getOptionsString()));
        newWidget.setNavcomponent(JSON.parseObject(widget.getNavcomponentString()));
        newWidget.setGroupName(widget.getGroupName());
        newWidget.setImage(widget.getImage());
        newWidget.setComponentName(widget.getName());
        newWidget.setSrc(widget.getSrc());
        return newWidget;
    }

    @Override
    public List<Widget> findByGroupId(String groupId) {
        return widgetRepository.findAllByGroupIdLikeAndIsRemovedFalseOrderByCreatedTimeDesc(groupId);
    }

    @Override
    public Page<Widget> list(String name, int page, int size) {
        Sort.Order updateTimeOrder = new Sort.Order(Sort.Direction.DESC, "createdTime");
        Sort sort = Sort.by(updateTimeOrder);
        //分页
        Pageable pageable = PageRequest.of(page, size, sort);
        Specification<Widget> specification = this.buildIntentSpecifications(name);
        return widgetRepository.findAll(specification, pageable);
    }

    @Override
    public List<Widget> findByGroupName(String groupName) {
        return widgetRepository.findAllByGroupNameLikeAndIsRemovedFalseOrderByCreatedTimeDesc(groupName);
    }

    /**
     * 看板只收事件；执行交给 HandlerRegistry。
     */
    @Override
    public int commitEvent(EventVo eventVo) {
        log.info("收到提交事件的请求参数：{}", eventVo);
        PageRoute pageRoute = iPageService.queryByEventNameAndWidgetId(eventVo.getEventName(), eventVo.getTarget().getWidgetId());
        if (pageRoute == null) {
            log.warn("未找到事件绑定：{}", eventVo);
            return EventResult.BINDING_MISSING;
        }
        if (Boolean.FALSE.equals(pageRoute.getEnabled())) {
            return EventResult.OK;
        }
        try {
            return handlerRegistry.execute(eventVo, pageRoute);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.warn("commitEvent failed", e);
            return EventResult.EXECUTE_FAILED;
        }
    }


    public Specification<Widget> buildIntentSpecifications(String name)
    {
        return (Specification<Widget>) (root, criteriaQuery, criteriaBuilder) -> {
            Predicate predicate = criteriaBuilder.and(criteriaBuilder.equal(root.get("isRemoved"), false));
            if(StringUtils.isNotEmpty(name)){
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.like(root.get("name"), "%" + name + "%"));
            }
            return predicate;
        };
    }
}
