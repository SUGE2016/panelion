package com.cloume.maps.flexibleKanban.service.Impl;

import com.cloume.maps.flexibleKanban.dao.PanelWidgetRelationRepository;
import com.cloume.maps.flexibleKanban.model.PanelWidgetRelation;
import com.cloume.maps.flexibleKanban.service.IPanelWidgetRelationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/20-16:25
 */
@Service
public class PanelWidgetRelationServiceImpl implements IPanelWidgetRelationService {

    @Autowired
    private PanelWidgetRelationRepository panelWidgetRelationRepository;

    @Override
    public JpaRepository<PanelWidgetRelation, String> getRepository() {
        return panelWidgetRelationRepository;
    }

    @Override
    public PanelWidgetRelation create() {
        return new PanelWidgetRelation();
    }

    @Override
    public void updateName(String name, String widgetId) {
        panelWidgetRelationRepository.updateName( name,widgetId);
    }

    @Override
    public List<PanelWidgetRelation> findAllByPanelId(String panelId) {
        return panelWidgetRelationRepository.findAllByPanelId(panelId);
    }
}
