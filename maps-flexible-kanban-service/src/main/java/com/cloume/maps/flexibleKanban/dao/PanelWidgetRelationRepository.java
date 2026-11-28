package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.PanelWidgetRelation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/20-16:23
 */
@Repository
public interface PanelWidgetRelationRepository extends JpaRepository<PanelWidgetRelation, String>, JpaSpecificationExecutor<PanelWidgetRelation> {

    @Transactional
    @Query(value = "update  PanelWidgetRelation  set widgetName=?1 where id=?2")
    @Modifying
    void updateName(String name, String widgetId);

    List<PanelWidgetRelation> findAllByPanelId(String id);
}
