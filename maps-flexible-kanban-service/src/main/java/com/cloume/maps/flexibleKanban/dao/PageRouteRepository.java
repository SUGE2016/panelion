package com.cloume.maps.flexibleKanban.dao;


import com.cloume.maps.flexibleKanban.model.PageRoute;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * @ClassName PageRouteRepository
 * @Description
 * @Author gyy
 * @Date 2022/9/30 14:48
 */
public interface PageRouteRepository extends JpaRepository<PageRoute, String>, JpaSpecificationExecutor<PageRoute> {


    List<PageRoute> findAllByAppIdAndPageId(String appId, String pageId);


    PageRoute findByWidgetIdAndPanelId(String widgetId, String panelId);

    @Transactional
    @Modifying
    @Query(value = "update PageRoute set isRemoved=true where id=?1 ")
    void deletePageRoute(String id);

    @Transactional
    @Modifying
    @Query(value = "update PageRoute set isRemoved=false where appId=?1 and pageId=?2")
    void updatePageRoute(String appId, String pageId);

    PageRoute findPageRouteByEventNameAndWidgetIdAndIsRemovedIsFalse(String eventName, String widgetId);
}
