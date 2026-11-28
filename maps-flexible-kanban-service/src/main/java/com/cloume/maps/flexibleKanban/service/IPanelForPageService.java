package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.model.PanelForPage;
import com.cloume.maps.flexibleKanban.model.view.PanelForPageView;

import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/20-15:32
 */
public interface IPanelForPageService extends IBaseService<PanelForPage> {
    List<PanelForPageView> findListByPageId(String id);

    PanelForPageView findTreeByPageId(String id);

    List<PanelForPage> findDeletedListByPageId(String pageId);

    List<PanelForPageView> findListByPageIdVo(String id);

    PanelForPageView findTreeByPageIdVo(String id);

    PanelForPage split(String panelId, String axis, String side);

    PanelForPage merge(String panelId, String otherId);

    PanelForPage insertAfter(String panelId, String side);

    PanelForPage removeSlot(String panelId);
}
