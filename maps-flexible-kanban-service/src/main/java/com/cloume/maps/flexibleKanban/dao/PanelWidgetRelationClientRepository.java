package com.cloume.maps.flexibleKanban.dao;

import com.cloume.maps.flexibleKanban.model.client.PanelWidgetRelationClient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @ClassName PanelWidgetRelationClientRepository
 * @Description
 * @Author gyy
 * @Date 2023/6/14 13:11
 */
public interface PanelWidgetRelationClientRepository extends JpaRepository<PanelWidgetRelationClient, String>, JpaSpecificationExecutor<PanelWidgetRelationClient> {
    List<PanelWidgetRelationClient> findAllByPanelId(String id);

    @Transactional
    @Modifying
    @Query(value = "update PanelWidgetRelationClient set isRemoved=true where id=?1 ")
    void deletePanelWidgetRelationVoById(String id);
}
