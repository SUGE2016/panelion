package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.model.PanelWidgetRelation;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/20-16:24
 */
public interface IPanelWidgetRelationService extends IBaseService<PanelWidgetRelation> {


    void updateName( String name,String widgetId);

    List<PanelWidgetRelation> findAllByPanelId(String panelId);

}
